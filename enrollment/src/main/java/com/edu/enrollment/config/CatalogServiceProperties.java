package com.edu.enrollment.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties(prefix = "services.catalog")
@Validated
public class CatalogServiceProperties {

    @NotBlank(message = "CATALOG_SERVICE_URL (services.catalog.url) обязателен и не может быть пустым")
    @Pattern(regexp = "^https?://.+", message = "CATALOG_SERVICE_URL должен быть корректным HTTP/HTTPS URL")
    private String url;

    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
}
