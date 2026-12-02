package com.zhibo.parking.common;

import java.util.List;

/**
 * 与 Node 版分页 data 一致：{ list, total }
 */
public class PageData<T> {

    private List<T> list;
    private long total;

    public PageData() {
    }

    public PageData(List<T> list, long total) {
        this.list = list;
        this.total = total;
    }

    public List<T> getList() {
        return list;
    }

    public void setList(List<T> list) {
        this.list = list;
    }

    public long getTotal() {
        return total;
    }

    public void setTotal(long total) {
        this.total = total;
    }
}
