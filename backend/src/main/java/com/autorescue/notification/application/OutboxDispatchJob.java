package com.autorescue.notification.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs the outbox dispatcher in the background every autorescue.outbox.interval (default 5 s), counted from
 * the end of the previous run (architecture section 5.4). On by default; tests switch it off with
 * autorescue.outbox.dispatcher.enabled=false and call {@link OutboxDispatcher#dispatchDue()} themselves.
 */
@Component
@ConditionalOnBooleanProperty(name = "autorescue.outbox.dispatcher.enabled", matchIfMissing = true)
public class OutboxDispatchJob {

	private static final Logger log = LoggerFactory.getLogger(OutboxDispatchJob.class);

	private final OutboxDispatcher dispatcher;

	public OutboxDispatchJob(OutboxDispatcher dispatcher) {
		this.dispatcher = dispatcher;
	}

	@Scheduled(initialDelayString = "${autorescue.outbox.interval:PT5S}",
			fixedDelayString = "${autorescue.outbox.interval:PT5S}")
	public void run() {
		try {
			this.dispatcher.dispatchDue();
		}
		catch (RuntimeException ex) {
			// Messages stay PENDING and are tried again in the next run. Type only: no payload in the logs.
			log.warn("Outbox run failed ({}); trying again in the next run", ex.getClass().getName());
		}
	}

}
