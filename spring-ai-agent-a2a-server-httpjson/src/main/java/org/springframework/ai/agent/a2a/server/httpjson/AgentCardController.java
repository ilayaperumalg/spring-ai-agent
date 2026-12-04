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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serves the public agent card.
 *
 * @author Ilayaperumal Gopinathan
 * @author Christian Tzolov
 * @author Thorben Janssen
 */
@RestController
public class AgentCardController {

	private final String agentCardJson;

	public AgentCardController(AgentCard agentCard) {
		try {
			this.agentCardJson = JsonUtil.toJson(agentCard);
		}
		catch (JsonProcessingException ex) {
			throw new IllegalArgumentException("Cannot serialize the agent card", ex);
		}
	}

	@GetMapping(path = "/.well-known/agent-card.json", produces = MediaType.APPLICATION_JSON_VALUE)
	public String getAgentCard() {
		return this.agentCardJson;
	}

}
