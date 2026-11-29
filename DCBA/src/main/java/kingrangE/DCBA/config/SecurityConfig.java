package kingrangE.DCBA.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .addFilterBefore(new AuthRateLimitFilter(System::nanoTime,
                        path -> path.startsWith("/api/practice/"), 180), CsrfFilter.class)
                .addFilterAfter(new AuthRateLimitFilter(), CsrfFilter.class)
                .authorizeHttpRequests(auth -> auth
                        .anyRequest().permitAll())
                .formLogin(login -> login.disable())
                .logout(logout -> logout.disable());

        return http.build();
    }
}
