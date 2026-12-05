package cm.ngaoundere.ift533.agrimarche.web;

import cm.ngaoundere.ift533.agrimarche.config.AppProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

@TestConfiguration
public class WebTestConfig {

    @Bean
    public AppProperties appProperties() {
        return new AppProperties();
    }
}
