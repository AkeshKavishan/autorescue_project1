package archfixtures.bad.common.common.security;

import archfixtures.bad.common.user.application.UserService;

/** VIOLATION: common depends on nothing else (rule 4). */
public class SecurityConfig {

	private UserService users;

}
