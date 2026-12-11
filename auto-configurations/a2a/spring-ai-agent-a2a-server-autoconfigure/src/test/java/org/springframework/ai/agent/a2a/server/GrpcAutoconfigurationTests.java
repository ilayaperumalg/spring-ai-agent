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
import java.net.ServerSocket;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Server;
import org.a2aproject.sdk.client.Client;
import org.a2aproject.sdk.client.MessageEvent;
import org.a2aproject.sdk.client.TaskEvent;
import org.a2aproject.sdk.client.config.ClientConfig;
import org.a2aproject.sdk.client.transport.grpc.GrpcTransport;
import org.a2aproject.sdk.client.transport.grpc.GrpcTransportConfigBuilder;
import org.a2aproject.sdk.server.agentexecution.AgentExecutor;
import org.a2aproject.sdk.server.requesthandlers.RequestHandler;
import org.a2aproject.sdk.spec.AgentCapabilities;
import org.a2aproject.sdk.spec.AgentCard;
import org.a2aproject.sdk.spec.AgentInterface;
import org.a2aproject.sdk.spec.Message;
import org.a2aproject.sdk.spec.Part;
import org.a2aproject.sdk.spec.TextPart;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.ResolvableType;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link GrpcAutoconfiguration}.
 *
 * @author Ilayaperumal Gopinathan
 */
@ExtendWith(OutputCaptureExtension.class)
class GrpcAutoconfigurationTests {

	private static final AgentExecutor ECHO = (context,
			emitter) -> emitter.sendMessage("Echo " + context.getMessage()
				.parts()
				.stream()
				.map(part -> ((TextPart) part).text())
				.collect(Collectors.joining()));

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
		.withConfiguration(AutoConfigurations.of(GrpcAutoconfiguration.class));

	@Test
	void aGrpcInterfaceStartsAServerAnsweringTheAgent() throws Exception {
		int port = freePort();
		this.contextRunner.withPropertyValues("a2a.grpc.port=" + port)
			.withUserConfiguration(Agents.class)
			.withInitializer(registerCards(new AgentInterface("GRPC", "localhost:" + port)))
			.run(context -> {
				assertThat(context.getBeansOfType(Server.class)).hasSize(1);
				assertThat(context.getBean(Server.class).isShutdown()).isFalse();
				assertThat(echoOf("localhost:" + port)).isEqualTo("Echo hello");
			});
	}

	@Test
	void theServerListensOnThePortSettingNotOnTheOneOfTheUrl(CapturedOutput output) throws Exception {
		int port = freePort();
		this.contextRunner.withPropertyValues("a2a.grpc.port=" + port)
			.withUserConfiguration(Agents.class)
			.withInitializer(registerCards(new AgentInterface("GRPC", "https://example.com/a2a/grpc")))
			.run(context -> assertThat(context.getBean(Server.class).getPort()).isEqualTo(port));
		assertThat(output).contains("does not use TLS");
	}

	@Test
	void aPlaintextUrlIsNotWarnedAbout(CapturedOutput output) throws Exception {
		int port = freePort();
		this.contextRunner.withPropertyValues("a2a.grpc.port=" + port)
			.withUserConfiguration(Agents.class)
			.withInitializer(registerCards(new AgentInterface("GRPC", "localhost:" + port)))
			.run(context -> assertThat(context.getBeansOfType(Server.class)).hasSize(1));
		assertThat(output).doesNotContain("does not use TLS");
	}

	@Test
	void noGrpcInterfaceStartsNoServer() {
		this.contextRunner.withUserConfiguration(Agents.class)
			.withInitializer(registerCards(new AgentInterface("JSONRPC", "http://localhost:8080/")))
			.run(context -> assertThat(context.getBeansOfType(Server.class)).isEmpty());
	}

	@Test
	void aGrpcInterfaceOfAnotherVersionStartsNoServer() {
		this.contextRunner.withUserConfiguration(Agents.class)
			.withInitializer(registerCards(new AgentInterface("GRPC", "localhost:1", null, "0.3")))
			.run(context -> assertThat(context.getBeansOfType(Server.class)).isEmpty());
	}

	@Test
	void closingTheContextShutsTheServerDown() throws Exception {
		int port = freePort();
		Server[] server = new Server[1];
		this.contextRunner.withPropertyValues("a2a.grpc.port=" + port)
			.withUserConfiguration(Agents.class)
			.withInitializer(registerCards(new AgentInterface("GRPC", "localhost:" + port)))
			.run(context -> server[0] = context.getBean(Server.class));
		assertThat(server[0].isShutdown()).isTrue();
	}

	@Test
	void aServerOfTheApplicationIsKept() {
		Server own = io.grpc.ServerBuilder.forPort(0).build();
		this.contextRunner.withUserConfiguration(Agents.class)
			.withBean("own", Server.class, () -> own)
			.withInitializer(registerCards(new AgentInterface("GRPC", "localhost:1")))
			.run(context -> assertThat(context.getBeansOfType(Server.class)).containsOnlyKeys("own"));
	}

	private static ApplicationContextInitializer<ConfigurableApplicationContext> registerCards(
			AgentInterface... interfaces) {
		return context -> {
			RootBeanDefinition definition = new RootBeanDefinition();
			definition
				.setTargetType(ResolvableType.forClassWithGenerics(Map.class, AgentCard.class, RequestHandler.class));
			definition.setInstanceSupplier(() -> cards(interfaces));
			((BeanDefinitionRegistry) context).registerBeanDefinition("cards", definition);
		};
	}

	private static Map<AgentCard, RequestHandler> cards(AgentInterface... interfaces) {
		AgentCard card = AgentCard.builder()
			.name("test-agent")
			.description("Agent under test")
			.version("1.0")
			.capabilities(AgentCapabilities.builder().streaming(true).build())
			.defaultInputModes(List.of("text"))
			.defaultOutputModes(List.of("text"))
			.skills(List.of())
			.supportedInterfaces(List.of(interfaces))
			.build();
		return Map.of(card, Agents.REQUEST_HANDLER);
	}

	private static String echoOf(String target) throws Exception {
		ManagedChannel channel = ManagedChannelBuilder.forTarget(target).usePlaintext().build();
		AgentCard card = cards(new AgentInterface("GRPC", target)).keySet().iterator().next();
		CompletableFuture<String> echo = new CompletableFuture<>();
		try (Client client = Client.builder(card)
			.clientConfig(new ClientConfig.Builder().setStreaming(false).build())
			.withTransport(GrpcTransport.class, new GrpcTransportConfigBuilder().channelFactory(url -> channel))
			.build()) {
			Message message = Message.builder()
				.messageId("1")
				.role(Message.Role.ROLE_USER)
				.parts(List.<Part<?>>of(new TextPart("hello")))
				.build();
			client.sendMessage(message, List.of((event, agentCard) -> {
				if (event instanceof MessageEvent messageEvent) {
					echo.complete(((TextPart) messageEvent.getMessage().parts().get(0)).text());
				}
				else if (event instanceof TaskEvent) {
					echo.completeExceptionally(new IllegalStateException("Unexpected task " + event));
				}
			}), echo::completeExceptionally);
			return echo.get(10, TimeUnit.SECONDS);
		}
		finally {
			channel.shutdownNow();
		}
	}

	private static int freePort() throws IOException {
		try (ServerSocket socket = new ServerSocket(0)) {
			return socket.getLocalPort();
		}
	}

	@Configuration(proxyBeanMethods = false)
	static class Agents {

		// Not a bean, which the context would shut down when it closes
		static final RequestHandler REQUEST_HANDLER = new RequestHandlerFactory(ECHO, Executors.newCachedThreadPool())
			.requestHandler();

		@Bean
		Executor executor() {
			return Executors.newCachedThreadPool();
		}

	}

}
