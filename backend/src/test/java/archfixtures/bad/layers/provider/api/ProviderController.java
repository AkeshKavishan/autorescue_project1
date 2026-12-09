package archfixtures.bad.layers.provider.api;

import archfixtures.bad.layers.provider.infra.ProviderRepository;

/** VIOLATION: a controller must call an application service, not a repository (section 4.2). */
public class ProviderController {

	private ProviderRepository repository;

}
