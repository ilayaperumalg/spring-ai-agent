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

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.MethodDescriptor;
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

	private static final AgentInterface GRPC = new AgentInterface(TransportProtocol.GRPC.asString(), "localhost:9998",
			"", AgentInterface.CURRENT_PROTOCOL_VERSION);

	// The URLs of the channels the gRPC transport was created for
	private final List<String> grpcUrls = new ArrayList<>();

	private final Function<String, Channel> channelFactory = url -> {
		this.grpcUrls.add(url);
		return new UnusedChannel(url);
	};

	@Test
	void jsonRpcIsTheOnlyTransportByDefault() {
		assertThat(A2ANativeRemoteAgent.builder(card(JSONRPC)).build()).isNotNull();
		assertThatIllegalStateException().isThrownBy(() -> A2ANativeRemoteAgent.builder(card(HTTP_JSON)).build());
	}

	@Test
	void restTransportCanBeSelected() {
		assertThat(A2ANativeRemoteAgent.builder(card(HTTP_JSON)).restTransport().build()).isNotNull();
	}

	@Test
	void onlyTheSelectedTransportsAreUsed() {
		assertThatIllegalStateException()
			.isThrownBy(() -> A2ANativeRemoteAgent.builder(card(JSONRPC)).restTransport().build());
	}

	@Test
	void selectedTransportsArePreferredInTheirOrderRatherThanTheOrderOfTheCard() {
		A2ANativeRemoteAgent.builder(card(JSONRPC, GRPC)).grpcTransport(this.channelFactory).jsonRpcTransport().build();
		assertThat(this.grpcUrls).isNotEmpty().containsOnly(GRPC.url());

		this.grpcUrls.clear();
		A2ANativeRemoteAgent.builder(card(GRPC, JSONRPC)).jsonRpcTransport().grpcTransport(this.channelFactory).build();
		assertThat(this.grpcUrls).isEmpty();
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

	/**
	 * A channel that is never called.
	 */
	private static final class UnusedChannel extends Channel {

		private final String authority;

		UnusedChannel(String authority) {
			this.authority = authority;
		}

		@Override
		public <Q, R> ClientCall<Q, R> newCall(MethodDescriptor<Q, R> methodDescriptor, CallOptions callOptions) {
			throw new UnsupportedOperationException("No call expected");
		}

		@Override
		public String authority() {
			return this.authority;
		}

	}

}
