package archfixtures.bad.domainweb.review.domain;

import org.springframework.web.util.UriComponentsBuilder;

/** VIOLATION: domain classes contain no Spring web code (section 4.2). */
public class Review {

	private UriComponentsBuilder link;

}
