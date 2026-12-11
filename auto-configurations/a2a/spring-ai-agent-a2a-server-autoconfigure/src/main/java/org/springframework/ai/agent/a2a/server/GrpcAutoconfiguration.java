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

import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.Executor;

import io.grpc.Server;
import io.grpc.ServerBuilder;
import org.a2aproject.sdk.server.requesthandlers.RequestHandler;
import org.a2aproject.sdk.spec.AgentCard;
import org.a2aproject.sdk.spec.AgentInterface;
import org.a2aproject.sdk.spec.TransportProtocol;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.jspecify.annotations.Nullable;

import org.springframework.ai.agent.a2a.server.grpc.A2AGrpcService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * Starts a gRPC server serving the agent cards that have a gRPC 1.0 interface. The server
 * listens on the {@code a2a.grpc.port} port, 9090 by default: the URL of the interface is
 * the address clients connect to, which is not necessarily the one the server binds.
 *
 * @author Ilayaperumal Gopinathan
 */
@ConditionalOnClass(A2AGrpcService.class)
public class GrpcAutoconfiguration {

	private static final Log logger = LogFactory.getLog(GrpcAutoconfiguration.class);

	@Bean(destroyMethod = "shutdownNow")
	@ConditionalOnMissingBean(Server.class)
	public @Nullable Server grpcServer(Map<AgentCard, RequestHandler> agentDefinitions, Executor executor,
			@Value("${a2a.grpc.port:9090}") int port) throws IOException {
		ServerBuilder<?> serverBuilder = null;

		for (Entry<AgentCard, RequestHandler> entry : agentDefinitions.entrySet()) {
			AgentCard agentCard = entry.getKey();
			for (AgentInterface supportedInterface : agentCard.supportedInterfaces()) {
				if (TransportProtocol.GRPC.asString().equals(supportedInterface.protocolBinding())
						&& "1.0".equals(supportedInterface.protocolVersion())) {
					if (serverBuilder == null) {
						serverBuilder = ServerBuilder.forPort(port);
					}
					if (supportedInterface.url().toLowerCase(Locale.ROOT).startsWith("https://")) {
						logger.warn("The agent card '" + agentCard.name() + "' advertises the gRPC interface "
								+ supportedInterface.url() + ", but the gRPC server does not use TLS: terminate TLS "
								+ "in front of it, or define your own Server bean");
					}
					serverBuilder.addService(new A2AGrpcService(entry.getValue(), agentCard, executor));
				}
			}
		}
		// No gRPC interface, no server
		return (serverBuilder != null) ? serverBuilder.build().start() : null;
	}

}
