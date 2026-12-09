package archfixtures.bad.forbiddenmodule.notification.application;

import archfixtures.bad.forbiddenmodule.provider.application.ProviderService;

/** VIOLATION: notification may use no business module (section 4.1, rule 3). */
public class NotificationService {

	private ProviderService providers;

}
