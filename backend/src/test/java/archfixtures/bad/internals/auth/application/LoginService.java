package archfixtures.bad.internals.auth.application;

import archfixtures.bad.internals.user.infra.UserRepository;

/** VIOLATION: auth may use user, but only through user.application, not its repository (rule 1). */
public class LoginService {

	private UserRepository users;

}
