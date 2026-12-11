package com.kiri.server.domain.image.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
public class ImageConfirmExecutorConfig {

    @Bean(name = "imageConfirmExecutor", defaultCandidate = false)
    public ThreadPoolTaskExecutor imageConfirmExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(8);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("image-confirm-");
        executor.setRejectedExecutionHandler((task, pool) -> task.run());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        return executor;
    }
}
