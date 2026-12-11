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
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.Executor;

import org.a2aproject.sdk.server.requesthandlers.RequestHandler;
import org.a2aproject.sdk.spec.AgentCard;
import org.a2aproject.sdk.spec.AgentInterface;
import org.a2aproject.sdk.spec.TransportProtocol;

import org.springframework.ai.agent.a2a.server.grpc.A2AGrpcService;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;

/**
 * Registers an {@link A2AGrpcService} bean for each gRPC 1.0 interface of the agent
 * cards.
 *
 * @author Ilayaperumal Gopinathan
 */
@ConditionalOnClass(A2AGrpcService.class)
public class GrpcAutoconfiguration {

	@Bean
	public BeanDefinitionRegistryPostProcessor grpcServer(Map<AgentCard, RequestHandler> agentDefinitions,
			Executor executor) {

		return registry -> {
			for (Entry<AgentCard, RequestHandler> entry : agentDefinitions.entrySet()) {
				AgentCard agentCard = entry.getKey();
				List<AgentInterface> interfaces = agentCard.supportedInterfaces();
				for (int i = 0; i < interfaces.size(); i++) {
					AgentInterface supportedInterface = interfaces.get(i);
					if (TransportProtocol.GRPC.asString().equals(supportedInterface.protocolBinding())
							&& "1.0".equals(supportedInterface.protocolVersion())) {

						registry.registerBeanDefinition(agentCard.name() + "-" + i,
								BeanDefinitionBuilder.genericBeanDefinition(A2AGrpcService.class)
									.addConstructorArgValue(entry.getValue())
									.addConstructorArgValue(agentCard)
									.addConstructorArgValue(executor)
									.getBeanDefinition());
					}
				}
			}

		};
	}

}
