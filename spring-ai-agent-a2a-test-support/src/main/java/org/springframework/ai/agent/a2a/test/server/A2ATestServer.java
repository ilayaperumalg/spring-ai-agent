/*
 * Copyright 2023-present the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.springframework.ai.agent.a2a.test.server;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.ExecutorService;

import org.a2aproject.sdk.server.agentexecution.AgentExecutor;
import org.a2aproject.sdk.server.events.InMemoryQueueManager;
import org.a2aproject.sdk.server.events.MainEventBus;
import org.a2aproject.sdk.server.events.MainEventBusProcessor;
import org.a2aproject.sdk.server.requesthandlers.DefaultRequestHandler;
import org.a2aproject.sdk.server.requesthandlers.RequestHandler;
import org.a2aproject.sdk.server.tasks.InMemoryTaskStore;
import org.a2aproject.sdk.spec.AgentCapabilities;
import org.a2aproject.sdk.spec.AgentCard;

import org.springframework.util.Assert;
import org.springframework.util.ReflectionUtils;

/**
 * An in-memory A2A request handler for the tests, with longer timeouts than the SDK
 * defaults.
 *
 * @author Ilayaperumal Gopinathan
 */
public final class A2ATestServer implements AutoCloseable {

	private final MainEventBusProcessor eventBusProcessor;

	private final DefaultRequestHandler requestHandler;

	public A2ATestServer(AgentExecutor agentExecutor, ExecutorService executor) {
		InMemoryTaskStore taskStore = new InMemoryTaskStore();
		MainEventBus eventBus = new MainEventBus();
		InMemoryQueueManager queueManager = new InMemoryQueueManager(taskStore, eventBus);
		// Push notifications are not under test: a no-op sender is enough
		this.eventBusProcessor = new MainEventBusProcessor(eventBus, taskStore, (event, task) -> {
		}, queueManager);
		this.requestHandler = DefaultRequestHandler.builder()
			.agentExecutor(agentExecutor)
			.taskStore(taskStore)
			.queueManager(queueManager)
			.mainEventBusProcessor(this.eventBusProcessor)
			.executor(executor)
			.eventConsumerExecutor(executor)
			.authorizationRequired(false)
			.pushNotificationsEnabled(false)
			.build();
		// The SDK builder hard-codes timeouts of 5 and 2 seconds, too short for a cold
		// JVM
		setTimeout("agentCompletionTimeoutSeconds", 120);
		setTimeout("consumptionCompletionTimeoutSeconds", 10);
	}

	public RequestHandler requestHandler() {
		return this.requestHandler;
	}

	public static AgentCard.Builder cardBuilder() {
		return AgentCard.builder()
			.name("test-agent")
			.description("Agent under test")
			.version("1.0")
			.capabilities(AgentCapabilities.builder().streaming(true).build())
			.defaultInputModes(List.of("text"))
			.defaultOutputModes(List.of("text"))
			.skills(List.of());
	}

	@Override
	public void close() {
		// Its thread would otherwise outlive the server, and stop() is not public
		Method stop = ReflectionUtils.findMethod(MainEventBusProcessor.class, "stop");
		Assert.state(stop != null, "No method stop() in MainEventBusProcessor");
		ReflectionUtils.makeAccessible(stop);
		ReflectionUtils.invokeMethod(stop, this.eventBusProcessor);
	}

	private void setTimeout(String name, int seconds) {
		Field timeout = ReflectionUtils.findField(DefaultRequestHandler.class, name);
		Assert.state(timeout != null, () -> "No field " + name + " in DefaultRequestHandler");
		ReflectionUtils.makeAccessible(timeout);
		ReflectionUtils.setField(timeout, this.requestHandler, seconds);
	}

}
