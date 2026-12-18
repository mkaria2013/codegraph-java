package com.acme.shop.jobs;

import com.acme.shop.dao.StockDao;
import com.acme.shop.order.OrderService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ReportJob {
    private final OrderService orderService;
    private final StockDao stockDao;

    public ReportJob(OrderService orderService, StockDao stockDao) {
        this.orderService = orderService;
        this.stockDao = stockDao;
    }

    @Scheduled(cron = "0 0 2 * * *")
    public void nightly() {
        orderService.purge();
        stockDao.purge(30);
    }
}
