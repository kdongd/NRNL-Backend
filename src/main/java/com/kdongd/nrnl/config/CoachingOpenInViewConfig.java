package com.kdongd.nrnl.config;

import jakarta.persistence.EntityManagerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

// 스프링 기본 OSIV(Open Session In View)는 요청이 끝날 때까지 DB 연결을 쥐고 있다.
// 코칭 API는 AI 응답을 최대 약 21초 기다리므로, 그동안 연결을 쥐면 풀(5개)이 바닥나서
// 운동 저장·조회 API까지 멈춘다. 그래서 기본 OSIV는 끄고(application.yml),
// 같은 장치를 /coaching 경로만 빼고 직접 등록한다. 다른 API의 동작은 그대로다.
//
// EntityManagerFactory가 없는 환경(@WebMvcTest 같은 슬라이스 테스트)에서도 깨지지 않도록
// ObjectProvider로 받는다.
@Configuration
public class CoachingOpenInViewConfig implements WebMvcConfigurer {

    private final ObjectProvider<EntityManagerFactory> entityManagerFactory;

    public CoachingOpenInViewConfig(ObjectProvider<EntityManagerFactory> entityManagerFactory) {
        this.entityManagerFactory = entityManagerFactory;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        EntityManagerFactory emf = entityManagerFactory.getIfAvailable();
        if (emf == null) {
            return;
        }

        OpenEntityManagerInViewInterceptor interceptor = new OpenEntityManagerInViewInterceptor();
        interceptor.setEntityManagerFactory(emf);

        registry.addWebRequestInterceptor(interceptor)
                .addPathPatterns("/**")
                .excludePathPatterns("/coaching", "/coaching/**");
    }
}
