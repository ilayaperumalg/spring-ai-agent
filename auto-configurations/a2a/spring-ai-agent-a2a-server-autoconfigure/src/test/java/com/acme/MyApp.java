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

package com.acme;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.LineNumberReader;
import java.io.StringReader;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.a2aproject.sdk.server.agentexecution.AgentExecutor;
import org.a2aproject.sdk.server.agentexecution.RequestContext;
import org.a2aproject.sdk.server.requesthandlers.RequestHandler;
import org.a2aproject.sdk.server.tasks.AgentEmitter;
import org.a2aproject.sdk.spec.AgentCapabilities;
import org.a2aproject.sdk.spec.AgentCard;
import org.a2aproject.sdk.spec.AgentInterface;
import org.a2aproject.sdk.spec.TextPart;

import org.springframework.ai.agent.Agent;
import org.springframework.ai.agent.a2a.server.AgentExecutorAdapter;
import org.springframework.ai.agent.a2a.server.ConvertingAgent;
import org.springframework.ai.agent.a2a.server.ConvertingAgentBuilder;
import org.springframework.ai.agent.a2a.server.RequestHandlerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class MyApp {

	@Bean
	public ExecutorService executorService() {
		return new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<Runnable>());
	}

	@Bean
	public Map<AgentCard, RequestHandler> myCards(ExecutorService executorService) {
		AgentCard card = AgentCard.builder()
			.name("test-agent")
			.description("Agent under test")
			.version("1.0")
			.capabilities(AgentCapabilities.builder().streaming(true).build())
			.defaultInputModes(List.of("text"))
			.defaultOutputModes(List.of("text"))
			.skills(List.of())
			.supportedInterfaces(List.of( //
					new AgentInterface("JSONRPC", "http://localhost:8888/"),
					new AgentInterface("HTTP+JSON", "http://localhost:8888/"),
					new AgentInterface("HTTP+JSON", "http://localhost:8888/", null, "0.3"),
					new AgentInterface("GRPC", "http://localhost:8888/"),
					new AgentInterface("JSONRPC", "http://localhost:8888/", null, "0.3")))
			.build();

		AgentExecutor agentExecutor = (RequestContext context, AgentEmitter emitter) -> {
			emitter.sendMessage("Echo " + context.getMessage()
				.parts()
				.stream()
				.map(p -> ((TextPart) p).text())
				.collect(Collectors.joining()));
		};
		var handler = new RequestHandlerFactory(agentExecutor, executorService).requestHandler();
		return Map.of(card, handler);
	}

	public static void main(String[] args) throws IOException {
		SpringApplication.run(MyApp.class, new String[] { "--server.port=8888" });
	}

	//@Bean
	Pair turnMyAgentIOIntoA2A(Agent<?, ?> springAIAgent) {
		var a2a = ConvertingAgent.builder(springAIAgent)
				.build();
		return new Pair(null, new AgentExecutorAdapter(a2a));
	}

	record Pair(AgentCard agentCard, AgentExecutor agentExecutor) {}

}
