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

import org.a2aproject.sdk.server.requesthandlers.RequestHandler;
import org.a2aproject.sdk.spec.AgentCard;
import org.a2aproject.sdk.spec.Artifact;
import org.a2aproject.sdk.spec.Part;

import org.springframework.ai.agent.Agent;

/**
 * An agent exposed as an A2A server: declare one bean of this type per agent to expose,
 * and every transport on the classpath serves it according to the interfaces of its card.
 * The request handler is shared by the transports, so that a task is visible over all of
 * them.
 *
 * @param agentCard the card of the agent, whose interfaces tell where it is served
 * @param requestHandler the handler running the agent
 * @author Ilayaperumal Gopinathan
 */
public record A2AServerAgent(AgentCard agentCard, RequestHandler requestHandler) {

	/**
	 * Expose any Spring AI agent. Its input and output are converted to and from A2A
	 * parts with the defaults of {@link ConvertingAgent}, unless it already is a
	 * {@link ConvertingAgent}, built with its own converters.
	 */
	@SuppressWarnings("unchecked")
	public static A2AServerAgent of(AgentCard agentCard, Agent<?, ?> agent, ExecutorService executorService) {
		Agent<List<Part<?>>, List<Artifact>> a2aAgent = (agent instanceof ConvertingAgent)
				? (Agent<List<Part<?>>, List<Artifact>>) agent : ConvertingAgent.builder(agent).build();
		return new A2AServerAgent(agentCard,
				new RequestHandlerFactory(new AgentExecutorAdapter(a2aAgent), executorService).requestHandler());
	}

}
