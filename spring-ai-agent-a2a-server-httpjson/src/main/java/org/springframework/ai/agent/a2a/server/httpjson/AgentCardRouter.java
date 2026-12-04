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

package org.springframework.ai.agent.a2a.server.httpjson;

import org.a2aproject.sdk.jsonrpc.common.json.JsonProcessingException;
import org.a2aproject.sdk.jsonrpc.common.json.JsonUtil;
import org.a2aproject.sdk.spec.AgentCard;

import org.springframework.http.MediaType;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerResponse;

/**
 * Serves the public agent card.
 *
 * @author Ilayaperumal Gopinathan
 * @author Christian Tzolov
 * @author Thorben Janssen
 */
public final class AgentCardRouter {

	private AgentCardRouter() {
	}

	/**
	 * Create the route serving the given agent card.
	 */
	public static RouterFunction<ServerResponse> routerFunction(AgentCard agentCard) {
		String agentCardJson;
		try {
			agentCardJson = JsonUtil.toJson(agentCard);
		}
		catch (JsonProcessingException ex) {
			throw new IllegalArgumentException("Cannot serialize the agent card", ex);
		}
		return RouterFunctions.route()
			.GET("/.well-known/agent-card.json",
					request -> ServerResponse.ok().contentType(MediaType.APPLICATION_JSON).body(agentCardJson))
			.build();
	}

}
