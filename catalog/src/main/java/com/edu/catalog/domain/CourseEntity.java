package com.edu.catalog.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "courses")
public class CourseEntity {

    @Id
    private Long courseId;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal price;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal premiumPrice;

    @Column(nullable = false)
    private Integer availableSeats;

    @Column(nullable = false)
    private Long teacherId;

    public CourseEntity() {}

    public CourseEntity(Long courseId, String title, BigDecimal price, BigDecimal premiumPrice, Integer availableSeats, Long teacherId) {
        this.courseId = courseId;
        this.title = title;
        this.price = price;
        this.premiumPrice = premiumPrice;
        this.availableSeats = availableSeats;
        this.teacherId = teacherId;
    }

    public Long getCourseId() { return courseId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public BigDecimal getPremiumPrice() { return premiumPrice; }
    public void setPremiumPrice(BigDecimal premiumPrice) { this.premiumPrice = premiumPrice; }
    public Integer getAvailableSeats() { return availableSeats; }
    public void setAvailableSeats(Integer availableSeats) { this.availableSeats = availableSeats; }
    public Long getTeacherId() { return teacherId; }
    public void setTeacherId(Long teacherId) { this.teacherId = teacherId; }
}
