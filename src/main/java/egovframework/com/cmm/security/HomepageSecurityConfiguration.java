package egovframework.com.cmm.security;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import org.egovframe.rte.fdl.security.bean.EgovAccessDeniedHandler;
import org.egovframe.rte.fdl.security.config.EgovSecurityConfig;
import org.egovframe.rte.fdl.security.config.EgovSecurityConfigReader;
import org.egovframe.rte.fdl.security.userdetails.jdbc.EgovJdbcUserDetailsManager;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.hierarchicalroles.RoleHierarchyImpl;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RegexRequestMatcher;
import org.springframework.util.Assert;

/** 실행환경의 설정·사용자 매핑과 Spring Security 7의 요청 인가를 연결한다. */
@EnableWebSecurity
public class HomepageSecurityConfiguration {

	@Bean
	EgovSecurityConfig egovSecurityConfig() {
		EgovSecurityConfig config = new EgovSecurityConfigReader().readConfig();
		Assert.isTrue("bcrypt".equalsIgnoreCase(config.getHash()), "hash = bcrypt 설정이 필요합니다.");
		Assert.isTrue("regex".equalsIgnoreCase(config.getRequestMatcherType()), "DB URL 규칙은 정규식이어야 합니다.");
		Assert.isTrue(config.isCsrf() && config.isSniff() && config.isXssProtection() && !config.isCacheControl(),
				"CSRF와 보안 헤더 보호를 활성화해야 합니다.");
		return config;
	}

	@Bean
	JdbcTemplate securityJdbcTemplate(BeanFactory beans, EgovSecurityConfig config) {
		return new JdbcTemplate(beans.getBean(config.getDataSource(), DataSource.class));
	}

	@Bean
	RoleHierarchy roleHierarchy(JdbcTemplate jdbc, EgovSecurityConfig config) {
		StringBuilder hierarchy = new StringBuilder();
		jdbc.query(config.getSqlHierarchicalRoles(), (RowCallbackHandler) row -> {
			hierarchy.append(row.getString("child")).append(" > ").append(row.getString("parent")).append('\n');
		});
		return RoleHierarchyImpl.fromHierarchy(hierarchy.toString());
	}

	@Bean
	EgovJdbcUserDetailsManager jdbcUserService(JdbcTemplate jdbc, RoleHierarchy hierarchy, EgovSecurityConfig config) {
		EgovJdbcUserDetailsManager users = new EgovJdbcUserDetailsManager();
		users.setDataSource(jdbc.getDataSource());
		users.setUsersByUsernameQuery(config.getJdbcUsersByUsernameQuery());
		users.setAuthoritiesByUsernameQuery(config.getJdbcAuthoritiesByUsernameQuery());
		users.setMapClass(config.getJdbcMapClass());
		users.setRoleHierarchy(hierarchy);
		return users;
	}

	@Bean
	Map<String, List<String>> requestMap(JdbcTemplate jdbc, EgovSecurityConfig config) {
		Map<String, List<String>> rules = new LinkedHashMap<>();
		jdbc.query(config.getSqlRolesAndUrl(), (RowCallbackHandler) row -> {
			rules.computeIfAbsent(row.getString("url"), key -> new ArrayList<>()).add(row.getString("authority"));
		});
		return rules;
	}

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, EgovSecurityConfig config,
			EgovJdbcUserDetailsManager users, @Qualifier("requestMap") Map<String, List<String>> rules) throws Exception {
		DaoAuthenticationProvider provider = new DaoAuthenticationProvider(users);
		provider.setPasswordEncoder(new BCryptPasswordEncoder());
		http.authenticationManager(new ProviderManager(provider))
			.authorizeHttpRequests(auth -> {
				// 공개 페이지에도 쿼리 문자열에 따라 별도 권한이 필요하므로 DB 규칙부터 ROLE_SORT 순으로 적용한다.
				rules.forEach((pattern, roles) -> auth.requestMatchers(RegexRequestMatcher.regexMatcher(pattern))
						.hasAnyAuthority(roles.toArray(String[]::new)));
				config.getPermitAllPatterns().forEach(pattern -> auth.requestMatchers(PathPatternRequestMatcher.pathPattern(pattern)).permitAll());
				auth.anyRequest().authenticated();
			})
			.formLogin(form -> form.loginPage(config.getLoginUrl()).loginProcessingUrl(config.getLoginProcessUrl())
					.defaultSuccessUrl(config.getDefaultTargetUrl(), config.isAlwaysUseDefaultTargetUrl())
					.failureUrl(config.getLoginFailureUrl()))
			.logout(logout -> logout.logoutUrl(config.getLogoutUrl()).logoutSuccessUrl(config.getLogoutSuccessUrl()))
			.sessionManagement(session -> session.sessionConcurrency(concurrency -> concurrency
					.maximumSessions(config.getConcurrentMaxSessons()).expiredUrl(config.getConcurrentExpiredUrl())
					.maxSessionsPreventsLogin(config.isErrorIfMaximumExceeded())))
			.exceptionHandling(errors -> errors.authenticationEntryPoint(new LoginUrlAuthenticationEntryPoint(config.getLoginUrl()))
					.accessDeniedHandler(new EgovAccessDeniedHandler(config)))
			.headers(headers -> headers.frameOptions(frame -> {
				if ("SAMEORIGIN".equalsIgnoreCase(config.getXframeOptions())) {
					frame.sameOrigin();
				} else {
					frame.deny();
				}
			}));
		return http.build();
	}
}
