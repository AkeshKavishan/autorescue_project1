package archfixtures.good.assistance.application;

import archfixtures.good.assistance.domain.AssistanceRequest;
import archfixtures.good.assistance.infra.RequestRepository;
import archfixtures.good.common.time.AppClock;
import archfixtures.good.discovery.application.ProviderSearch;
import archfixtures.good.notification.application.NotificationService;

/** Uses its own domain and infra, two allowed modules through their application package, and common. */
public class RequestService {

	private RequestRepository repository;

	private AssistanceRequest request;

	private ProviderSearch providerSearch;

	private NotificationService notifications;

	private AppClock clock;

}
