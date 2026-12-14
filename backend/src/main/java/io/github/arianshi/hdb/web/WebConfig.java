package io.github.arianshi.hdb.web;

import io.github.arianshi.hdb.AppProperties;
import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web wiring: the filter argument resolver, CORS for the API (so the UI can run on its own dev server), and the
 * friendly addresses of the exported pages.
 */
@Configuration(proxyBeanMethods = false)
public class WebConfig implements WebMvcConfigurer {

    private final AppProperties props;
    private final FiltersArgumentResolver filters;

    public WebConfig(AppProperties props, FiltersArgumentResolver filters) {
        this.props = props;
        this.filters = filters;
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(filters);
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(props.corsOrigins().toArray(String[]::new))
                .allowedMethods("GET", "POST", "OPTIONS")
                .allowedHeaders("*");
    }

    /** The exported pages are named {@code insights.html} and {@code ask.html}; the clean addresses forward to them. */
    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addViewController("/insights").setViewName("forward:/insights.html");
        registry.addViewController("/ask").setViewName("forward:/ask.html");
    }
}
