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

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;

import org.a2aproject.sdk.common.A2AHeaders;
import org.a2aproject.sdk.server.requesthandlers.RequestHandler;
import org.a2aproject.sdk.spec.AgentCard;
import org.a2aproject.sdk.spec.AgentInterface;
import org.a2aproject.sdk.spec.TransportProtocol;
import org.a2aproject.sdk.transport.jsonrpc.handler.JSONRPCHandler;

import org.springframework.ai.agent.a2a.server.jsonrpc.JSONRPCHandlerAdapter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.util.Assert;
import org.springframework.web.servlet.function.RequestPredicate;
import org.springframework.web.servlet.function.RequestPredicates;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.RouterFunctions.Builder;
import org.springframework.web.servlet.function.ServerResponse;

@ConditionalOnClass(JSONRPCHandlerAdapter.class)
public class JSONRPCAutoconfiguration {

	@Bean
	public RouterFunction<ServerResponse> jsonrpcRouting(Map<AgentCard, RequestHandler> agentDefinitions,
			Executor executor) {
		Builder routerFunction = RouterFunctions.route();

		boolean registeredAtLeastOne = false;

		for (Entry<AgentCard, RequestHandler> entry : agentDefinitions.entrySet()) {
			var agentCard = entry.getKey();
			var requestHandler = entry.getValue();

			// Card says
			// 1. http://my.server/some/endpoint => JSONRPC => 1.0
			// 1. http://my.server/some/endpoint => REST => 1.0
			// 1. http://my.server/some/endpoint => JSONRPC => 0.3

			// 1. http://my.server/some/endpoint => JSONRPC => 0.3

			// 2. http://my.server/some/endpoint => HTTP+REST

			Map<String, Map<String, List<AgentInterface>>> collisions = agentCard.supportedInterfaces()
				.stream()
				.collect(Collectors.groupingBy(AgentInterface::url,
						Collectors.groupingBy(AgentInterface::protocolVersion)));

			for (AgentInterface supportedInterface : agentCard.supportedInterfaces()) {
				if (TransportProtocol.JSONRPC.asString().equals(supportedInterface.protocolBinding())
						&& "1.0".equals(supportedInterface.protocolVersion())) {

					RequestPredicate predicate = pathPartOfInterfaceMatch(supportedInterface);

					Map<String, List<AgentInterface>> perVersionMap = collisions.get(supportedInterface.url());
					Assert.notNull(perVersionMap, "true by design");
					if (perVersionMap.size() > 1) {
						// More than one binding on that URL.
						predicate = predicate.and(protocolVersionMatch(supportedInterface));
						List<AgentInterface> sameUrlsameVersion = perVersionMap.get("1.0");
						Assert.notNull(sameUrlsameVersion, "true by design");
						if (sameUrlsameVersion.size() > 1) {
							// More than one binding on that URL+1.0 tuple, fail for now
							// throw new IllegalStateException();
						}
					}

					JSONRPCHandler sdkHandler = new JSONRPCHandler(agentCard, requestHandler, executor);
					JSONRPCHandlerAdapter adapter = new JSONRPCHandlerAdapter(sdkHandler);
					routerFunction.POST(predicate, adapter::handleRequest);
					registeredAtLeastOne = true;

				}

			}
		}
		if (registeredAtLeastOne) {
			return routerFunction.build();
		}
		else {
			return request -> Optional.empty();
		}
	}

	/**
	 * Customizable by user, goes from http://my-public.server.com:80/foo/bar to /foo/bar
	 */
	private static RequestPredicate pathPartOfInterfaceMatch(AgentInterface agentInterface) {
		URI uri = URI.create(agentInterface.url());
		return RequestPredicates.path(uri.getPath());
	}

	private static RequestPredicate protocolVersionMatch(AgentInterface agentInterface) {
		return request -> {
			var hs = request.headers().header(A2AHeaders.A2A_VERSION);
			return hs.size() == 1 && agentInterface.protocolVersion().equals(hs.get(0));
		};
	}

}
