package nhom03.natfuticket.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

@ConfigurationProperties("app.homepage-cache")
public record HomepageCacheProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("natfu:home:v1") String prefix,
        @DefaultValue("5m") Duration bannerTtl,
        @DefaultValue("30s") Duration eventTtl,
        @DefaultValue("30m") Duration categoryTtl,
        @DefaultValue("200ms") Duration timeout) {}
