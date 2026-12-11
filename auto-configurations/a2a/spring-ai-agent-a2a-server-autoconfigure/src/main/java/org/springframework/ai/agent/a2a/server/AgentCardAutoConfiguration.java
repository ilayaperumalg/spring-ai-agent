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

import java.util.Map;
import java.util.Optional;

import org.a2aproject.sdk.server.requesthandlers.RequestHandler;
import org.a2aproject.sdk.spec.AgentCard;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerResponse;

@AutoConfiguration
public class AgentCardAutoConfiguration {

	@Bean
	public RouterFunction<ServerResponse> cardRouting(Map<AgentCard, RequestHandler> agentDefinitions) {
		if (agentDefinitions.size() == 1) {
			AgentCard card = agentDefinitions.keySet().iterator().next();
			return RouterFunctions.route()
				.GET(".well-known/agent-card.json",
						req -> ServerResponse.ok().contentType(MediaType.APPLICATION_JSON).body(card))
				.build();
		}
		else {
			return request -> Optional.empty();
		}
	}

}
