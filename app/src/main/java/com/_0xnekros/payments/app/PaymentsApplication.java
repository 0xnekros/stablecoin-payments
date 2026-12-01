package com._0xnekros.payments.app;

import com._0xnekros.payments.ledger.LedgerInfo;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class PaymentsApplication {

    public static void main(String[] args) {
        SpringApplication.run(PaymentsApplication.class, args);
    }

    @Bean
    CommandLineRunner wiring() {
        return args -> System.out.println("app sees module: " + LedgerInfo.name());
    }
}
