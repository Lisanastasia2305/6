package com.edu.catalog.service;

import com.edu.catalog.domain.CourseEntity;
import com.edu.catalog.repository.CourseRepository;
import com.edu.catalog.repository.SeatReservationRepository;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Service
public class CatalogSeedService {

    private final CourseRepository courseRepository;
    private final SeatReservationRepository reservationRepository;

    public CatalogSeedService(CourseRepository courseRepository, SeatReservationRepository reservationRepository) {
        this.courseRepository = courseRepository;
        this.reservationRepository = reservationRepository;
    }

    @PostConstruct
    public void init() {
        if (courseRepository.count() == 0) {
            seedDefaults();
        }
    }

    @Transactional
    public void resetAll() {
        reservationRepository.deleteAll();
        courseRepository.deleteAll();
        seedDefaults();
    }

    @Transactional
    public void seedDefaults() {
        // Сохраняем точные названия и цены из ЛР №4 (Задания 13 и 17: совместимость API 1.0)
        courseRepository.save(new CourseEntity(1L, "Spring Boot Microservices", new BigDecimal("12000.00"), new BigDecimal("1990.00"), 10, 201L));
        courseRepository.save(new CourseEntity(2L, "HighLoad Systems & Linux", new BigDecimal("18500.00"), new BigDecimal("2990.00"), 10, 202L));
        courseRepository.save(new CourseEntity(3L, "Reactive Programming in Java", new BigDecimal("15000.00"), new BigDecimal("2490.00"), 10, 201L));
        courseRepository.save(new CourseEntity(4L, "Sold Out Course", new BigDecimal("9900.00"), new BigDecimal("1490.00"), 0, 202L));
    }
}
