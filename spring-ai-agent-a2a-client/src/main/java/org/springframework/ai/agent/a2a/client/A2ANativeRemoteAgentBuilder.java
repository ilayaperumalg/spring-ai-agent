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

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

import io.grpc.Channel;
import org.a2aproject.sdk.client.Client;
import org.a2aproject.sdk.client.ClientBuilder;
import org.a2aproject.sdk.client.config.ClientConfig;
import org.a2aproject.sdk.client.config.ClientConfig.Builder;
import org.a2aproject.sdk.client.transport.grpc.GrpcTransport;
import org.a2aproject.sdk.client.transport.grpc.GrpcTransportConfigBuilder;
import org.a2aproject.sdk.client.transport.jsonrpc.JSONRPCTransport;
import org.a2aproject.sdk.client.transport.jsonrpc.JSONRPCTransportConfigBuilder;
import org.a2aproject.sdk.client.transport.rest.RestTransport;
import org.a2aproject.sdk.client.transport.rest.RestTransportConfig;
import org.a2aproject.sdk.client.transport.rest.RestTransportConfigBuilder;
import org.a2aproject.sdk.spec.A2AClientException;
import org.a2aproject.sdk.spec.AgentCard;
import org.jspecify.annotations.Nullable;

import org.springframework.ai.agent.AbstractAgentBuilder;
import org.springframework.util.Assert;

/**
 * Builder of an {@link A2ANativeRemoteAgent}, for the remote agent of an agent card.
 *
 * @author Ilayaperumal Gopinathan
 * @author Eric Bottard
 */
public class A2ANativeRemoteAgentBuilder extends AbstractAgentBuilder<A2ANativeRemoteAgentBuilder> {

	protected final AgentCard agentCard;

	protected Consumer<ClientBuilder> clientBuilderCustomizer = clientBuilder -> {
	};

	protected Consumer<ClientConfig.Builder> clientConfigBuilderCustomizer = clientConfigBuilder -> {
	};

	protected Duration timeout = Duration.ofMinutes(5);

	// The transports selected, in order of preference: none means JSON-RPC only
	protected final List<Consumer<ClientBuilder>> transports = new ArrayList<>();

	/**
	 * Create a builder for the remote agent of the given agent card.
	 */
	public A2ANativeRemoteAgentBuilder(AgentCard agentCard) {
		Assert.notNull(agentCard, "agentCard must not be null");
		this.agentCard = agentCard;
	}

	/**
	 * Use the JSON-RPC transport.
	 */
	public A2ANativeRemoteAgentBuilder jsonRpcTransport() {
		this.transports.add(clientBuilder -> clientBuilder.withTransport(JSONRPCTransport.class,
				new JSONRPCTransportConfigBuilder()));
		return self();
	}

	/**
	 * Use the HTTP+JSON (REST) transport with the default configuration.
	 */
	public A2ANativeRemoteAgentBuilder restTransport() {
		return restTransport(new RestTransportConfigBuilder().build());
	}

	/**
	 * Use the HTTP+JSON (REST) transport with the given configuration.
	 */
	public A2ANativeRemoteAgentBuilder restTransport(RestTransportConfig config) {
		Assert.notNull(config, "config must not be null");
		this.transports.add(clientBuilder -> clientBuilder.withTransport(RestTransport.class, config));
		return self();
	}

	/**
	 * Use the gRPC transport with the given channel factory.
	 */
	public A2ANativeRemoteAgentBuilder grpcTransport(Function<String, Channel> channelFactory) {
		Assert.notNull(channelFactory, "channelFactory must not be null");
		this.transports.add(clientBuilder -> clientBuilder.withTransport(GrpcTransport.class,
				new GrpcTransportConfigBuilder().channelFactory(channelFactory)));
		return self();
	}

	/**
	 * Customize the builder of the A2A clients, replacing any previous customizer.
	 */
	public A2ANativeRemoteAgentBuilder configureClient(Consumer<ClientBuilder> clientBuilderCustomizer) {
		Assert.notNull(clientBuilderCustomizer, "clientBuilderCustomizer must not be null");
		this.clientBuilderCustomizer = clientBuilderCustomizer;
		return self();
	}

	/**
	 * Customize the configuration of the A2A clients, replacing any previous customizer.
	 * Its streaming flag is overridden, since a streaming and a non-streaming client are
	 * built, used depending on whether the model is asked to stream its responses.
	 */
	public A2ANativeRemoteAgentBuilder configureClientConfig(
			Consumer<ClientConfig.Builder> clientConfigBuilderCustomizer) {
		Assert.notNull(clientConfigBuilderCustomizer, "clientConfigBuilderCustomizer must not be null");
		this.clientConfigBuilderCustomizer = clientConfigBuilderCustomizer;
		return self();
	}

	/**
	 * Set how long to wait for the remote agent to end its task, 5 minutes by default.
	 */
	public A2ANativeRemoteAgentBuilder timeout(Duration timeout) {
		Assert.notNull(timeout, "timeout must not be null");
		this.timeout = timeout;
		return self();
	}

	@Override
	protected @Nullable String getName() {
		return this.agentCard.name();
	}

	@Override
	protected @Nullable String getDescription() {
		return this.agentCard.description();
	}

	/**
	 * Build the agent, with its A2A clients.
	 * @throws IllegalStateException if the A2A clients cannot be built
	 */
	public A2ANativeRemoteAgent build() {
		try {
			ClientBuilder clientBuilder = Client.builder(this.agentCard);
			Builder clientConfigBuilder = new Builder();
			if (this.transports.isEmpty()) {
				clientBuilder.withTransport(JSONRPCTransport.class, new JSONRPCTransportConfigBuilder());
			}
			else {
				this.transports.forEach(transport -> transport.accept(clientBuilder));
				// The SDK cannot remove a transport: follow the order of the selection
				// rather than the one of the card
				clientConfigBuilder.setUseClientPreference(true);
			}
			this.clientBuilderCustomizer.accept(clientBuilder);
			this.clientConfigBuilderCustomizer.accept(clientConfigBuilder);

			Client streamingClient = clientBuilder.clientConfig(clientConfigBuilder.setStreaming(true).build()).build();
			Client nonStreamingClient = clientBuilder.clientConfig(clientConfigBuilder.setStreaming(false).build())
				.build();
			return new A2ANativeRemoteAgent(this, streamingClient, nonStreamingClient);
		}
		catch (A2AClientException ex) {
			throw new IllegalStateException("Could not build the A2A clients for " + this.agentCard.name(), ex);
		}
	}

}
