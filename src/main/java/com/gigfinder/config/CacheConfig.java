package com.gigfinder.config;

import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Configuration;

/** Turns on @Cacheable; the cache itself (in memory or Redis) is chosen by spring.cache.type. */
@Configuration
@EnableCaching
public class CacheConfig {
}
