package com.olalla.plantplan.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
@ConditionalOnProperty(name = "springdoc.api-docs.enabled", havingValue = "true")
class OpenApiConfig {
    private static final String JWT = "bearerAuth";

    @Bean
    OpenAPI plantPlanApi() {
        return new OpenAPI()
                .info(new Info().title("PlantPlan API").version("v1"))
                .servers(List.of(new Server().url("/")))
                .components(new Components().addSecuritySchemes(JWT,
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(JWT));
    }

    @Bean
    OpenApiCustomizer publicOperations() {
        return api -> {
            api.getPaths().get("/api/health").getGet().setSecurity(List.of());
            api.getPaths().get("/api/catalog").getGet().setSecurity(List.of());
            api.getPaths().get("/api/auth/register").getPost().setSecurity(List.of());
            api.getPaths().get("/api/auth/login").getPost().setSecurity(List.of());
            api.getPaths().get("/api/users/email-change/confirm").getPost().setSecurity(List.of());
        };
    }
}
