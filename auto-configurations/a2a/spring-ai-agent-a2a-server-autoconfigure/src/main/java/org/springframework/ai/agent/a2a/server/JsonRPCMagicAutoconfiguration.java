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
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.Executor;

import org.a2aproject.sdk.server.agentexecution.AgentExecutor;
import org.a2aproject.sdk.server.requesthandlers.RequestHandler;
import org.a2aproject.sdk.spec.AgentCard;
import org.a2aproject.sdk.spec.AgentInterface;
import org.a2aproject.sdk.transport.jsonrpc.handler.JSONRPCHandler;

import org.springframework.ai.agent.a2a.server.jsonrpc.JSONRPCHandlerAdapter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.web.servlet.function.RequestPredicate;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.RouterFunctions.Builder;
import org.springframework.web.servlet.function.ServerResponse;

@ConditionalOnClass(JSONRPCHandlerAdapter.class)
public class JsonRPCMagicAutoconfiguration {


	@Bean
	public void magic(AgentExecutor agentExecutor, AgentCard agentCard) {

	}

	@Bean
	public RouterFunction<ServerResponse> magic2(Map<AgentCard, RequestHandler> agentDefinitions, Executor executor) {
		Builder routerFunction = RouterFunctions.route();

		for (Entry<AgentCard, RequestHandler> entry : agentDefinitions.entrySet()) {
			var agentCard = entry.getKey();
			var requestHandler = entry.getValue();

			// Card says
			// 1. http://my.server/some/endpoint => JSONRPC
			// 2. http://my.server/some/endpoint => HTTP+REST

			for (AgentInterface supportedInterface : agentCard.supportedInterfaces()) {
				if ("JSONRPC".equals(supportedInterface.protocolBinding())
						&& "1.0".equals(supportedInterface.protocolVersion())) {

					RequestPredicate predicate = pathPartOfInterfaceMatch(supportedInterface);
					JSONRPCHandler sdkHandler = new JSONRPCHandler(agentCard, requestHandler, executor);
					JSONRPCHandlerAdapter adapter = new JSONRPCHandlerAdapter(sdkHandler);
					routerFunction.POST(predicate, adapter::handleRequest);

				}

			}
		}
		return routerFunction.build();
	}


	/**
	 * Customizable by user, goes from http://my-public.server.com:80/foo/bar to /foo/bar
	 */
	private static RequestPredicate pathPartOfInterfaceMatch(AgentInterface agentInterface) {
		URI uri = URI.create(agentInterface.url());
		return request -> request.path().equals(uri.getPath());
	}

}
