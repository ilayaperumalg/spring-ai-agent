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

package org.springframework.ai.agent.a2a.server;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.a2aproject.sdk.spec.AgentCard;
import org.a2aproject.sdk.spec.AgentInterface;
import org.a2aproject.sdk.spec.Artifact;
import org.a2aproject.sdk.spec.Part;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.springframework.ai.agent.Agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Tests for {@link A2AServerAgent}.
 *
 * @author Ilayaperumal Gopinathan
 */
class A2AServerAgentTests {

	private final ExecutorService executorService = Executors.newCachedThreadPool();

	private final AgentCard card = RequestHandlerFactory.cardBuilder()
		.supportedInterfaces(List.of(new AgentInterface("JSONRPC", "http://localhost:8080/")))
		.build();

	@AfterEach
	void shutdown() {
		this.executorService.shutdownNow();
	}

	@Test
	@SuppressWarnings("unchecked")
	void aSpringAiAgentOfAnyTypeIsExposed() {
		Agent<String, Integer> springAiAgent = mock(Agent.class);

		A2AServerAgent agent = A2AServerAgent.of(this.card, springAiAgent, this.executorService);

		assertThat(agent.agentCard()).isSameAs(this.card);
		assertThat(agent.requestHandler()).isNotNull();
	}

	@Test
	@SuppressWarnings("unchecked")
	void aSpringAiAgentIsExposedWithItsCardAndAHandler() {
		Agent<List<Part<?>>, List<Artifact>> springAiAgent = mock(Agent.class);

		A2AServerAgent agent = A2AServerAgent.of(this.card, springAiAgent, this.executorService);

		assertThat(agent.agentCard()).isSameAs(this.card);
		assertThat(agent.requestHandler()).isNotNull();
	}

}
