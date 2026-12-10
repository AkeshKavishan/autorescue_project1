package com.autorescue.notification;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import com.autorescue.notification.domain.OutboxChannel;
import com.autorescue.notification.domain.OutboxMessage;
import com.autorescue.notification.domain.OutboxSender;

/** A fake sender for tests: records every message it is given and does what the test tells it to. */
public final class RecordingSender implements OutboxSender {

	/** What to do with a message: return = delivered, throw = this attempt failed. */
	@FunctionalInterface
	public interface Behaviour {

		void apply(OutboxMessage message) throws Exception;

	}

	private final OutboxChannel channel;

	private final List<OutboxMessage> calls = new CopyOnWriteArrayList<>();

	private volatile Behaviour behaviour = (message) -> {
	};

	public RecordingSender(OutboxChannel channel) {
		this.channel = channel;
	}

	@Override
	public OutboxChannel channel() {
		return this.channel;
	}

	@Override
	public void send(OutboxMessage message) throws Exception {
		this.calls.add(message);
		this.behaviour.apply(message);
	}

	public void behave(Behaviour behaviour) {
		this.behaviour = behaviour;
	}

	public void reset() {
		this.calls.clear();
		this.behaviour = (message) -> {
		};
	}

	public List<OutboxMessage> calls() {
		return List.copyOf(this.calls);
	}

	public List<UUID> calledIds() {
		return this.calls.stream().map(OutboxMessage::id).toList();
	}

}
