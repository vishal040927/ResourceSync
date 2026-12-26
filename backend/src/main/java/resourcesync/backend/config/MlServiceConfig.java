
package resourcesync.backend.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
public class MlServiceConfig {

    @Bean
    public RestClient mlRestClient() {

        return RestClient.builder()
                .baseUrl("http://127.0.0.1:8000")
                .build();
    }
}
