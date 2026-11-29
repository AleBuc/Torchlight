package alebuc.torchlight.configuration;

import alebuc.torchlight.consumer.KafkaEventConsumer;
import alebuc.torchlight.controller.MainScreenController;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AppConfiguration {

    @Bean
    public KafkaEventConsumer kafkaEventConsumer(KafkaProperties kafkaProperties) {
        return new KafkaEventConsumer(kafkaProperties);
    }

    @Bean
    public MainScreenController mainScreenController(KafkaEventConsumer kafkaEventConsumer) {
        return new MainScreenController(kafkaEventConsumer);
    }

}
