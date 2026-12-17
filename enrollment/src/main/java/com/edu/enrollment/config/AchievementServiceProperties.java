package com.edu.enrollment.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties(prefix = "services.achievement")
@Validated
public class AchievementServiceProperties {

    @NotBlank(message = "ACHIEVEMENT_SERVICE_URL обязателен")
    @Pattern(regexp = "^https?://.+", message = "ACHIEVEMENT_SERVICE_URL должен быть корректным HTTP/HTTPS URL")
    private String url;

    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
}
