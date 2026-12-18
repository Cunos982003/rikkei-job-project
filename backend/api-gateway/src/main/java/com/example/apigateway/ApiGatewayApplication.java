package com.example.apigateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class ApiGatewayApplication {

    public static void main(String[] args) {
        // Phải đặt trước khi java.net.http.HttpClient khởi tạo pool để ngắn hơn Tomcat keep-alive (60s),
        // tránh lỗi EOFException ("HTTP/1.1 header parser received no bytes") khi dùng lại kết nối cũ.
        if (System.getProperty("jdk.httpclient.keepalive.timeout") == null) {
            System.setProperty("jdk.httpclient.keepalive.timeout", "25");
        }
        SpringApplication.run(ApiGatewayApplication.class, args);
    }

}
