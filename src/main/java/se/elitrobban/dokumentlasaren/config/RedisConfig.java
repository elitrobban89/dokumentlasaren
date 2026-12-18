package se.elitrobban.dokumentlasaren.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import redis.clients.jedis.RedisClient;

/**
 * Redis-klienten, som RedisConnection i grupparbetet. Adressen kommer från REDIS_URL, så att
 * samma kod fungerar mot Docker lokalt och mot Redis i molnet (rediss:// med lösenord).
 */
@Configuration
public class RedisConfig {

    @Bean(destroyMethod = "close")
    public RedisClient redisClient(@Value("${redis.url}") String url) {
        return RedisClient.create(url);
    }
}
