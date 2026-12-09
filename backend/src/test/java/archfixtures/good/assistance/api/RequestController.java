package archfixtures.good.assistance.api;

import archfixtures.good.assistance.application.RequestService;
import archfixtures.good.assistance.domain.AssistanceRequest;

/** Entry point: calls one application service and maps the domain result. */
public class RequestController {

	private RequestService service;

	private AssistanceRequest lastResult;

}
