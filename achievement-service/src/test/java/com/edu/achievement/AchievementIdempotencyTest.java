package com.edu.achievement;

import com.edu.achievement.repository.AchievementRepository;
import com.edu.achievement.repository.InboxMessageRepository;
import com.edu.achievement.service.AchievementHandlerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = {
        "spring.datasource.url=jdbc:h2:mem:achtest;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.rabbitmq.dynamic=false",
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "spring.rabbitmq.listener.direct.auto-startup=false"
    }
)
class AchievementIdempotencyTest {

    @MockBean AmqpAdmin amqpAdmin;
    @MockBean RabbitTemplate rabbitTemplate;

    @Autowired AchievementHandlerService service;
    @Autowired AchievementRepository achievementRepository;
    @Autowired InboxMessageRepository inboxRepository;

    @BeforeEach
    void clean() {
        achievementRepository.deleteAll();
        inboxRepository.deleteAll();
    }

    @Test
    void duplicateEventDoesNotCreateSecondAchievement() {
        UUID eventId = UUID.randomUUID();

        boolean first = service.issueIdempotently(eventId, 1L, 101L, 1L);
        boolean second = service.issueIdempotently(eventId, 1L, 101L, 1L);

        assertTrue(first, "Первая обработка должна выдать достижение");
        assertFalse(second, "Повторная обработка должна быть погашена Inbox");
        assertEquals(999, achievementRepository.count(), "Достижение должно быть одно");
        assertEquals(1, inboxRepository.count(), "Запись в inbox должна быть одна");
    }
}