package dev.ibrahim.webhooks.delivery;

import dev.ibrahim.webhooks.shared.WebhookSecurityProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.net.http.HttpClient;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@EnableConfigurationProperties({DeliveryProperties.class, WebhookSecurityProperties.class})
public class WebhookDeliveryConfiguration {

    @Bean
    HttpClient webhookJdkHttpClient(DeliveryProperties properties) {
        return HttpClient.newBuilder()
                .connectTimeout(properties.getConnectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }
}
