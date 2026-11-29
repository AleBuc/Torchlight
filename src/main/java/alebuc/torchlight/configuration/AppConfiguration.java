package alebuc.torchlight.configuration;

import alebuc.torchlight.admin.TopicAdmin;
import alebuc.torchlight.consumer.KafkaEventConsumer;
import alebuc.torchlight.controller.MainScreenController;
import alebuc.torchlight.producer.KafkaEventProducer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AppConfiguration {

    @Bean
    public KafkaEventConsumer kafkaEventConsumer(KafkaProperties kafkaProperties) {
        return new KafkaEventConsumer(kafkaProperties);
    }

    @Bean
    public KafkaEventProducer kafkaEventProducer(KafkaProperties kafkaProperties) {
        return new KafkaEventProducer(kafkaProperties);
    }

    @Bean
    public TopicAdmin topicAdmin(KafkaProperties kafkaProperties) {
        return new TopicAdmin(kafkaProperties);
    }

    @Bean
    public MainScreenController mainScreenController(KafkaEventConsumer kafkaEventConsumer,
                                                     KafkaEventProducer kafkaEventProducer,
                                                     TopicAdmin topicAdmin) {
        return new MainScreenController(kafkaEventConsumer, kafkaEventProducer, topicAdmin);
    }

}
