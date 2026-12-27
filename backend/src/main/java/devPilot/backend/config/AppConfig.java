package devPilot.backend.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.crypto.encrypt.Encryptors;
import org.springframework.security.crypto.encrypt.TextEncryptor;

@Configuration
@EnableConfigurationProperties(AppProperties.class)
public class AppConfig {

    @Bean
    TextEncryptor textEncryptor(AppProperties properties) {
        String key = properties.encryptionKey();
        if (key == null || key.length() < 32) {
            throw new IllegalStateException(
                    "Set TOKEN_ENCRYPTION_KEY in backend/.env to at least 32 random characters");
        }
        return Encryptors.delux(key, saltFrom(key));
    }

    /** The salt must stay the same between restarts, so it is derived from the key. */
    private static String saltFrom(String key) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(("devpilot-salt:" + key).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 16);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Bean
    ThreadPoolTaskExecutor indexingExecutor() {
        return executor("indexing-", 2, 20);
    }

    @Bean
    ThreadPoolTaskExecutor chatExecutor() {
        return executor("chat-", 8, 20);
    }

    private static ThreadPoolTaskExecutor executor(String prefix, int threads, int queue) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix(prefix);
        executor.setCorePoolSize(threads);
        executor.setMaxPoolSize(threads);
        executor.setQueueCapacity(queue);
        return executor;
    }
}
