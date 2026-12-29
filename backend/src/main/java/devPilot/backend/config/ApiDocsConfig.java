package devPilot.backend.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The text at the top of Swagger UI. */
@Configuration
public class ApiDocsConfig {
    @Bean
    OpenAPI apiDocs() {
        return new OpenAPI().info(new Info()
                .title("DevPilot API")
                .version("1")
                .description("""
                        Ask questions about public GitHub repos.

                        Log in on the website first (http://localhost:3000). Requests from this page then use the same \
                        login. They are real: a question uses up some of the free AI limit, and a delete deletes.""")
                .license(new License().name("MIT").url("https://github.com/ShyamBabuJayswal/devPilot/blob/main/LICENSE")));
    }
}
