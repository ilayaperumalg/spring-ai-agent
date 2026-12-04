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

package org.springframework.ai.agent.a2a.client;

import java.util.List;

import org.a2aproject.sdk.client.transport.rest.RestTransport;
import org.a2aproject.sdk.client.transport.rest.RestTransportConfigBuilder;
import org.a2aproject.sdk.spec.AgentCapabilities;
import org.a2aproject.sdk.spec.AgentCard;
import org.a2aproject.sdk.spec.AgentInterface;
import org.a2aproject.sdk.spec.TransportProtocol;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

/**
 * Tests for {@link A2ANativeRemoteAgentBuilder} transports.
 *
 * @author Ilayaperumal Gopinathan
 */
class A2ANativeRemoteAgentBuilderTests {

	private static final AgentInterface JSONRPC = new AgentInterface(TransportProtocol.JSONRPC.asString(),
			"http://localhost:9999/", "", AgentInterface.CURRENT_PROTOCOL_VERSION);

	private static final AgentInterface HTTP_JSON = new AgentInterface(TransportProtocol.HTTP_JSON.asString(),
			"http://localhost:9999", "", AgentInterface.CURRENT_PROTOCOL_VERSION);

	@Test
	void jsonRpcIsTheOnlyTransportByDefault() {
		assertThat(A2ANativeRemoteAgent.builder(card(JSONRPC)).build()).isNotNull();
		assertThatIllegalStateException().isThrownBy(() -> A2ANativeRemoteAgent.builder(card(HTTP_JSON)).build());
	}

	@Test
	void customizerReplacesTheDefaultTransport() {
		assertThat(A2ANativeRemoteAgent.builder(card(HTTP_JSON))
			.configureClient(cb -> cb.withTransport(RestTransport.class, new RestTransportConfigBuilder()))
			.build()).isNotNull();
		assertThatIllegalStateException().isThrownBy(() -> A2ANativeRemoteAgent.builder(card(JSONRPC))
			.configureClient(cb -> cb.withTransport(RestTransport.class, new RestTransportConfigBuilder()))
			.build());
	}

	private static AgentCard card(AgentInterface... interfaces) {
		return AgentCard.builder()
			.name("test-agent")
			.description("Agent under test")
			.version("1.0")
			.capabilities(AgentCapabilities.builder().streaming(true).build())
			.defaultInputModes(List.of("text"))
			.defaultOutputModes(List.of("text"))
			.skills(List.of())
			.supportedInterfaces(List.of(interfaces))
			.build();
	}

}
