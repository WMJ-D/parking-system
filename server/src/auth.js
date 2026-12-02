const jwt = require('jsonwebtoken');
const crypto = require('crypto');
const pool = require('./db');

const SECRET = 'parking-system-secret-2026';

// access token 有效期（秒）：短一些，靠 refresh token 静默续期
const ACCESS_TTL = 30 * 60;
// refresh token 有效期（天）：每次刷新都会滑动顺延，活跃用户永不掉线
const REFRESH_TTL_DAYS = 7;

function signAccessToken(user) {
  return jwt.sign({ id: user.id, username: user.username, type: 'access' }, SECRET, { expiresIn: ACCESS_TTL });
}

function randomToken() {
  return crypto.randomBytes(32).toString('hex'); // 64 位十六进制
}

// 签发 refresh token 并落库（支持服务端撤销）
async function issueRefreshToken(userId) {
  const token = randomToken();
  const expires = new Date(Date.now() + REFRESH_TTL_DAYS * 86400000);
  await pool.query('INSERT INTO refresh_tokens (user_id, token, expires_at) VALUES (?,?,?)',
    [userId, token, expires]);
  return { refreshToken: token, refreshExpiresAt: expires.toISOString() };
}

// 清理已过期的刷新令牌，避免表无限增长
async function cleanupExpired() {
  try {
    await pool.query('DELETE FROM refresh_tokens WHERE expires_at < NOW()');
  } catch (e) { /* 清理失败不影响主流程 */ }
}

// 登录时一次性签发 access + refresh
async function issueTokenPair(user) {
  const accessToken = signAccessToken(user);
  const rt = await issueRefreshToken(user.id);
  return {
    token: accessToken,
    refreshToken: rt.refreshToken,
    expiresIn: ACCESS_TTL,
    refreshExpiresIn: REFRESH_TTL_DAYS * 86400,
    refreshExpiresAt: rt.refreshExpiresAt
  };
}

// 刷新：校验 -> 旧 refresh token 立即作废（旋转）-> 签发全新一对
// 返回 null 表示 refresh token 无效/过期
async function rotateRefreshToken(token) {
  if (!token) return null;
  const [rows] = await pool.query(
    `SELECT rt.id, rt.user_id, rt.expires_at, u.username, u.name, u.role
     FROM refresh_tokens rt JOIN users u ON u.id = rt.user_id
     WHERE rt.token = ?`, [token]);
  if (!rows.length) return null;
  const row = rows[0];
  // 过期则顺手删掉
  if (new Date(row.expires_at).getTime() <= Date.now()) {
    await pool.query('DELETE FROM refresh_tokens WHERE id = ?', [row.id]);
    return null;
  }
  // 旋转：旧的立即失效，防止被重放
  await pool.query('DELETE FROM refresh_tokens WHERE id = ?', [row.id]);
  const user = { id: row.user_id, username: row.username, name: row.name, role: row.role };
  const pair = await issueTokenPair(user);
  return { ...pair, user };
}

// 撤销单个刷新令牌（退出登录）
async function revokeRefreshToken(token) {
  if (!token) return;
  await pool.query('DELETE FROM refresh_tokens WHERE token = ?', [token]);
}

// 撤销某用户全部刷新令牌（改密码 / 被删号时强制下线所有会话）
async function revokeAllForUser(userId) {
  await pool.query('DELETE FROM refresh_tokens WHERE user_id = ?', [userId]);
}

async function auth(req, res, next) {
  const header = req.headers.authorization || '';
  const token = header.startsWith('Bearer ') ? header.slice(7) : (req.query.token || null);
  if (!token) return res.status(401).json({ code: 401, msg: '未登录' });
  try {
    const payload = jwt.verify(token, SECRET);
    // 只接受 access token，防止拿 refresh token 直接当访问凭证
    if (payload.type !== 'access') {
      return res.status(401).json({ code: 401, msg: '令牌类型错误' });
    }
    const [rows] = await pool.query('SELECT id, username, name, role FROM users WHERE id = ?', [payload.id]);
    if (!rows.length) return res.status(401).json({ code: 401, msg: '用户不存在' });
    req.user = rows[0];
    next();
  } catch (e) {
    const expired = e.name === 'TokenExpiredError';
    return res.status(401).json({ code: 401, msg: expired ? '登录已过期' : '登录状态无效', expired });
  }
}

function adminOnly(req, res, next) {
  if (req.user.role !== 'admin') return res.status(403).json({ code: 403, msg: '需要管理员权限' });
  next();
}

function maskSensitive(value) {
  if (value == null) return value;
  if (Array.isArray(value)) return value.map(maskSensitive);
  if (typeof value === 'object') {
    const out = {};
    for (const [k, v] of Object.entries(value)) {
      const key = String(k).toLowerCase().replace(/[-_]/g, '');
      out[k] = ['password', 'oldpassword', 'newpassword', 'confirmpassword', 'apikey', 'token', 'refreshtoken', 'authorization', 'secret'].includes(key)
        ? '******' : maskSensitive(v);
    }
    return out;
  }
  return value;
}

function cutText(s, max = 4000) {
  const t = String(s || '');
  return t.length > max ? t.slice(0, max) + '...(truncated)' : t;
}

async function log(username, action, detail = '', extra = {}) {
  try {
    await pool.query(
      `INSERT INTO logs (username, action, detail, method, path, query_string, request_body, response_code, response_body, ip, user_agent, duration_ms, status)
       VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)`,
      [username, action, String(detail || '').slice(0, 490),
        extra.method || '', extra.path || '', extra.query || '',
        extra.requestBody || null, extra.responseCode ?? null, extra.responseBody || null,
        extra.ip || '', extra.userAgent || '', extra.durationMs ?? null, extra.status || '']
    );
  } catch (e) { /* 日志失败不影响主流程 */ }
}

function clientIp(req) {
  const forwarded = String(req.headers['x-forwarded-for'] || '').split(',')[0].trim();
  const ip = forwarded || req.headers['x-real-ip'] || req.ip || req.socket?.remoteAddress || '';
  return String(ip).slice(0, 64);
}

function clientUa(req) {
  return String(req.headers['user-agent'] || '').slice(0, 400);
}

async function loginLog(username, userId, action, status, req, detail = '', extra = {}) {
  try {
    await pool.query(
      `INSERT INTO login_logs (username, user_id, action, status, ip, user_agent, detail, method, path, query_string, request_body, response_code, response_body, duration_ms)
       VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)`,
      [username || '', userId || null, action, status, clientIp(req), clientUa(req), String(detail || '').slice(0, 200),
        extra.method || (req && req.method) || '', extra.path || (req && req.path) || '', extra.query || (req && req.url && req.url.includes('?') ? req.url.split('?')[1] : '') || '',
        extra.requestBody || null, extra.responseCode ?? null, extra.responseBody || null, extra.durationMs ?? null]
    );
  } catch (e) { /* 登录日志失败不影响主流程 */ }
}

module.exports = {
  auth, adminOnly, log, loginLog, maskSensitive, cutText, clientIp, clientUa, SECRET,
  ACCESS_TTL, REFRESH_TTL_DAYS,
  signAccessToken, issueTokenPair, issueRefreshToken,
  rotateRefreshToken, revokeRefreshToken, revokeAllForUser, cleanupExpired
};
