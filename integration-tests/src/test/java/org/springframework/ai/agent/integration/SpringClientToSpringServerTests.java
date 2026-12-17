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

package org.springframework.ai.agent.integration;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import org.a2aproject.sdk.A2A;
import org.a2aproject.sdk.client.transport.grpc.GrpcTransport;
import org.a2aproject.sdk.client.transport.grpc.GrpcTransportConfigBuilder;
import org.a2aproject.sdk.client.transport.rest.RestTransport;
import org.a2aproject.sdk.client.transport.rest.RestTransportConfigBuilder;
import org.a2aproject.sdk.jsonrpc.common.json.JsonProcessingException;
import org.a2aproject.sdk.jsonrpc.common.json.JsonUtil;
import org.a2aproject.sdk.server.AgentCardCacheMetadata;
import org.a2aproject.sdk.server.agentexecution.AgentExecutor;
import org.a2aproject.sdk.server.agentexecution.RequestContext;
import org.a2aproject.sdk.server.config.DefaultValuesConfigProvider;
import org.a2aproject.sdk.server.events.InMemoryQueueManager;
import org.a2aproject.sdk.server.events.MainEventBus;
import org.a2aproject.sdk.server.events.MainEventBusProcessor;
import org.a2aproject.sdk.server.requesthandlers.DefaultRequestHandler;
import org.a2aproject.sdk.server.requesthandlers.RequestHandler;
import org.a2aproject.sdk.server.tasks.AgentEmitter;
import org.a2aproject.sdk.server.tasks.InMemoryTaskStore;
import org.a2aproject.sdk.spec.A2AError;
import org.a2aproject.sdk.spec.AgentCapabilities;
import org.a2aproject.sdk.spec.AgentCard;
import org.a2aproject.sdk.spec.AgentInterface;
import org.a2aproject.sdk.spec.Artifact;
import org.a2aproject.sdk.spec.Part;
import org.a2aproject.sdk.spec.TransportProtocol;
import org.a2aproject.sdk.transport.jsonrpc.handler.JSONRPCHandler;
import org.a2aproject.sdk.transport.rest.handler.RestHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import org.springframework.ai.agent.AbstractAgent;
import org.springframework.ai.agent.Agent;
import org.springframework.ai.agent.AgentRun;
import org.springframework.ai.agent.ExecutionContext;
import org.springframework.ai.agent.ExecutionPipeline;
import org.springframework.ai.agent.InteractionRequiredException;
import org.springframework.ai.agent.RunException;
import org.springframework.ai.agent.RunIdentification;
import org.springframework.ai.agent.a2a.client.A2AClientEvent;
import org.springframework.ai.agent.a2a.client.A2ARemoteAgent;
import org.springframework.ai.agent.a2a.server.AgentExecutorAdapter;
import org.springframework.ai.agent.a2a.server.ConvertingAgent;
import org.springframework.ai.agent.a2a.server.grpc.A2AGrpcService;
import org.springframework.ai.agent.a2a.server.httpjson.RestHandlerAdapter;
import org.springframework.ai.agent.a2a.server.jsonrpc.JSONRPCHandlerAdapter;
import org.springframework.ai.agent.checkpoint.CheckpointFeature;
import org.springframework.ai.agent.checkpoint.CheckpointStore;
import org.springframework.ai.agent.checkpoint.InMemoryCheckpointStore;
import org.springframework.ai.agent.graph.GraphAgent;
import org.springframework.ai.agent.graph.builtins.AgentNodes;
import org.springframework.ai.agent.serialization.SerializableStorage.Key;
import org.springframework.ai.graph.Graph;
import org.springframework.ai.graph.Node;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.Assert;
import org.springframework.util.ReflectionUtils;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests a Spring AI Agent A2A client calling a Spring AI Agent A2A server, over each
 * transport.
 *
 * @author Ilayaperumal Gopinathan
 */
@SpringBootTest(classes = SpringClientToSpringServerTests.A2AServerApplication.class,
		webEnvironment = WebEnvironment.DEFINED_PORT)
class SpringClientToSpringServerTests {

	// The card contains the ports, so they are chosen before the servers start
	private static final int PORT = freePort();

	private static final int GRPC_PORT = freePort();

	private final List<ManagedChannel> channels = new ArrayList<>();

	@Autowired
	private ServedAgent servedAgent;

	@DynamicPropertySource
	static void serverPort(DynamicPropertyRegistry registry) {
		registry.add("server.port", () -> PORT);
		registry.add("a2a.grpc.port", () -> GRPC_PORT);
	}

	@AfterEach
	void shutdownChannels() {
		this.channels.forEach(ManagedChannel::shutdownNow);
	}

	@ParameterizedTest(name = "{0}, clientStreaming={1}")
	@CsvSource({ "JSONRPC,false", "JSONRPC,true", "HTTP_JSON,false", "HTTP_JSON,true", "GRPC,false", "GRPC,true" })
	void clientGetsTheAnswerOfTheServedAgent(Transport transport, boolean clientStreaming) throws Exception {
		Agent<String, String> hello = agent("hello", (input, context) -> "Hello, " + input);
		this.servedAgent.serve(ConvertingAgent.builder(hello).build());

		String answer = client(transport, PORT, GRPC_PORT, null)
			.run("world", RunIdentification.random(), clientStreaming)
			.result()
			.output();

		assertThat(answer).isEqualTo("Hello, world");
	}

	@ParameterizedTest(name = "{0}, clientStreaming={1}")
	@CsvSource({ "JSONRPC,false", "JSONRPC,true", "HTTP_JSON,false", "HTTP_JSON,true", "GRPC,false", "GRPC,true" })
	void clientResumesAnInterruptedAgent(Transport transport, boolean clientStreaming) throws Exception {
		CheckpointStore serverCheckpoints = new InMemoryCheckpointStore();
		CheckpointStore clientCheckpoints = new InMemoryCheckpointStore();
		this.servedAgent
			.serve(ConvertingAgent.builder(birthdayAgent()).enable(new CheckpointFeature(serverCheckpoints)).build());
		Agent<String, String> client = client(transport, PORT, GRPC_PORT, clientCheckpoints);
		RunIdentification runId = RunIdentification.random();

		InteractionRequiredException interruption = assertThatExceptionOfType(InteractionRequiredException.class)
			.isThrownBy(() -> client.run("Ann", runId, clientStreaming).result())
			.actual();
		assertThat(interruption.getPayload()).isEqualTo("How old is Ann turning?");
		assertThat(interruption.getRunId()).isEqualTo(runId);

		String answer = client.resumeRun(runId, "42", clientStreaming).result().output();
		// The name, stored before the interruption, was restored by the server
		assertThat(answer).isEqualTo("Ann is 42");
	}

	@ParameterizedTest
	@EnumSource(Transport.class)
	void resumingATaskUnknownToTheServerFails(Transport transport) throws Exception {
		CheckpointStore serverCheckpoints = new InMemoryCheckpointStore();
		CheckpointStore clientCheckpoints = new InMemoryCheckpointStore();
		RunIdentification runId = RunIdentification.random();
		this.servedAgent
			.serve(ConvertingAgent.builder(birthdayAgent()).enable(new CheckpointFeature(serverCheckpoints)).build());

		assertThatExceptionOfType(InteractionRequiredException.class)
			.isThrownBy(() -> client(transport, PORT, GRPC_PORT, clientCheckpoints).run("Ann", runId, true).result());

		// A new server, with an empty task store: it does not know the task, whatever
		// checkpoints it shares with the first one
		int otherPort = freePort();
		int otherGrpcPort = freePort();
		try (ConfigurableApplicationContext other = new SpringApplicationBuilder(A2AServerApplication.class)
			.properties("server.port=" + otherPort, "a2a.grpc.port=" + otherGrpcPort)
			.run()) {
			other.getBean(ServedAgent.class)
				.serve(ConvertingAgent.builder(birthdayAgent())
					.enable(new CheckpointFeature(serverCheckpoints))
					.build());

			assertThatThrownBy(
					() -> client(transport, otherPort, otherGrpcPort, clientCheckpoints).resumeRun(runId, "42", true)
						.result())
				.isInstanceOf(RunException.class);
		}
	}

	@ParameterizedTest
	@EnumSource(Transport.class)
	void cancellingTheClientRunInterruptsTheServedAgent(Transport transport) throws Exception {
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch interrupted = new CountDownLatch(1);
		this.servedAgent.serve(ConvertingAgent.builder(blockingAgent(started, interrupted)).build());

		try (AgentRun<String> run = client(transport, PORT, GRPC_PORT, null).run("wait", RunIdentification.random(),
				true)) {
			assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
			// The client learns the id of the task from the events it receives
			var events = run.events();
			boolean taskKnown = false;
			while (!taskKnown && events.receiveNext()) {
				taskKnown = events.next() instanceof A2AClientEvent;
			}
			assertThat(taskKnown).isTrue();

			run.cancel();

			assertThat(interrupted.await(10, TimeUnit.SECONDS)).isTrue();
		}
	}

	@ParameterizedTest(name = "{0}, clientStreaming={1}")
	@CsvSource({ "JSONRPC,false", "JSONRPC,true", "HTTP_JSON,false", "HTTP_JSON,true", "GRPC,false", "GRPC,true" })
	void failureOfTheServedAgentFailsTheClientRun(Transport transport, boolean clientStreaming) throws Exception {
		AtomicInteger calls = new AtomicInteger();
		Agent<String, String> failing = agent("failing", (input, context) -> {
			calls.incrementAndGet();
			throw new IllegalStateException("boom");
		});
		this.servedAgent.serve(ConvertingAgent.builder(failing).build());

		assertThatThrownBy(
				() -> client(transport, PORT, GRPC_PORT, null).run("hi", RunIdentification.random(), clientStreaming)
					.result())
			.isInstanceOf(RunException.class);
		assertThat(calls).hasValue(1);
	}

	private Agent<String, String> client(Transport transport, int port, int grpcPort, CheckpointStore checkpointStore) {
		// The card lists every transport, and the client always has JSON-RPC: keep only
		// the interface under test, so that the client uses it
		AgentCard card = A2A.getAgentCard("http://localhost:" + port);
		List<AgentInterface> underTest = card.supportedInterfaces()
			.stream()
			.filter(i -> i.protocolBinding().equals(transport.protocol.asString()))
			.toList();
		var builder = A2ARemoteAgent.builder(AgentCard.builder(card).supportedInterfaces(underTest).build())
			.inputType(String.class)
			.outputType(String.class);
		builder.configureClient(cb -> {
			switch (transport) {
				case JSONRPC -> {
					// The default transport
				}
				case HTTP_JSON -> cb.withTransport(RestTransport.class, new RestTransportConfigBuilder());
				case GRPC ->
					cb.withTransport(GrpcTransport.class, new GrpcTransportConfigBuilder().channelFactory(url -> {
						ManagedChannel channel = ManagedChannelBuilder.forTarget(url).usePlaintext().build();
						this.channels.add(channel);
						return channel;
					}));
			}
		});
		if (checkpointStore != null) {
			builder.enable(new CheckpointFeature(checkpointStore));
		}
		return builder.build();
	}

	private static int freePort() {
		try (ServerSocket socket = new ServerSocket(0)) {
			return socket.getLocalPort();
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private static Agent<String, String> agent(String name, BiFunction<String, ExecutionContext, String> behavior) {
		return new AbstractAgent<>(name, name, new ParameterizedTypeReference<String>() {
		}, new ParameterizedTypeReference<String>() {
		}, Map.of(), ExecutionPipeline.builder().build()) {
			@Override
			protected String execute(String input, ExecutionContext context) {
				return behavior.apply(input, context);
			}
		};
	}

	private static Agent<String, String> blockingAgent(CountDownLatch started, CountDownLatch interrupted) {
		return agent("blocking", (input, context) -> {
			started.countDown();
			try {
				Thread.sleep(60_000);
			}
			catch (InterruptedException ex) {
				interrupted.countDown();
				Thread.currentThread().interrupt();
			}
			return "never delivered";
		});
	}

	private static Agent<String, String> birthdayAgent() {
		Key<String> name = Key.of("name", String.class);
		Node<String, String> remember = AgentNodes.builder("remember")
			.inputType(String.class)
			.outputType(String.class)
			.action((input, ctx) -> {
				ctx.getStorage().set(name, input);
				return input;
			})
			.build();
		// The answer is a String, which is what an A2A message carries by default
		Node<String, String> age = AgentNodes.interrupt("age", String.class, String.class,
				input -> "How old is %s turning?".formatted(input));
		Node<String, String> answer = AgentNodes.builder("answer")
			.inputType(String.class)
			.outputType(String.class)
			.action((years, ctx) -> "%s is %s".formatted(ctx.getStorage().get(name), years))
			.build();
		return GraphAgent.builder(Graph.sequence(remember).then(age).then(answer).build()).build();
	}

	/**
	 * Application serving an agent with the A2A server module.
	 */
	@SpringBootConfiguration
	@EnableAutoConfiguration
	static class A2AServerApplication {

		@Bean(destroyMethod = "shutdownNow")
		ExecutorService a2aThreads() {
			return Executors.newCachedThreadPool();
		}

		@Bean
		ServedAgent servedAgent() {
			return new ServedAgent();
		}

		@Bean(destroyMethod = "close")
		TestRequestHandler testRequestHandler(ServedAgent servedAgent, ExecutorService a2aThreads) {
			return new TestRequestHandler(servedAgent, a2aThreads);
		}

		@Bean
		AgentCard agentCard(@Value("${server.port}") int port, @Value("${a2a.grpc.port}") int grpcPort) {
			return AgentCard.builder()
				.name("test-agent")
				.description("Agent under test")
				.version("1.0")
				.capabilities(AgentCapabilities.builder().streaming(true).build())
				.defaultInputModes(List.of("text"))
				.defaultOutputModes(List.of("text"))
				.skills(List.of())
				.supportedInterfaces(List.of(
						new AgentInterface(TransportProtocol.JSONRPC.asString(), "http://localhost:" + port + "/", "",
								AgentInterface.CURRENT_PROTOCOL_VERSION),
						new AgentInterface(TransportProtocol.HTTP_JSON.asString(), "http://localhost:" + port, "",
								AgentInterface.CURRENT_PROTOCOL_VERSION),
						new AgentInterface(TransportProtocol.GRPC.asString(), "localhost:" + grpcPort, "",
								AgentInterface.CURRENT_PROTOCOL_VERSION)))
				.build();
		}

		@Bean
		RouterFunction<ServerResponse> jsonRpcRouter(AgentCard agentCard, TestRequestHandler testRequestHandler,
				ExecutorService a2aThreads) {
			JSONRPCHandlerAdapter adapter = new JSONRPCHandlerAdapter(
					new JSONRPCHandler(agentCard, testRequestHandler.requestHandler(), a2aThreads));
			return RouterFunctions.route().POST("/", adapter::handleRequest).build();
		}

		@Bean
		RouterFunction<ServerResponse> httpJsonRouter(AgentCard agentCard, TestRequestHandler testRequestHandler,
				ExecutorService a2aThreads) {
			RestHandlerAdapter adapter = new RestHandlerAdapter(
					new RestHandler(agentCard, new AgentCardCacheMetadata(agentCard, new DefaultValuesConfigProvider()),
							testRequestHandler.requestHandler(), a2aThreads));
			return RouterFunctions.route()
				.POST("/message:send", adapter::sendMessage)
				.POST("/message:stream", adapter::sendStreamingMessage)
				.GET("/tasks/{taskId}", adapter::getTask)
				.POST("/tasks/{taskId}:cancel", adapter::cancelTask)
				.POST("/tasks/{taskId}:subscribe", adapter::subscribeToTask)
				.GET("/tasks", adapter::listTasks)
				.POST("/tasks/{taskId}/pushNotificationConfigs", adapter::createTaskPushNotificationConfiguration)
				.GET("/tasks/{taskId}/pushNotificationConfigs/{configId}",
						adapter::getTaskPushNotificationConfiguration)
				.GET("/tasks/{taskId}/pushNotificationConfigs", adapter::listTaskPushNotificationConfigurations)
				.DELETE("/tasks/{taskId}/pushNotificationConfigs/{configId}",
						adapter::deleteTaskPushNotificationConfiguration)
				.GET("/extendedAgentCard", adapter::getExtendedAgentCard)
				.build();
		}

		@Bean
		RouterFunction<ServerResponse> agentCardRouter(AgentCard agentCard) throws JsonProcessingException {
			String json = JsonUtil.toJson(agentCard);
			return RouterFunctions.route()
				.GET("/.well-known/agent-card.json",
						request -> ServerResponse.ok().contentType(MediaType.APPLICATION_JSON).body(json))
				.build();
		}

		@Bean(destroyMethod = "shutdownNow")
		Server grpcServer(@Value("${a2a.grpc.port}") int grpcPort, AgentCard agentCard,
				TestRequestHandler testRequestHandler, ExecutorService a2aThreads) throws IOException {
			return ServerBuilder.forPort(grpcPort)
				.addService(new A2AGrpcService(testRequestHandler.requestHandler(), agentCard, a2aThreads))
				.build()
				.start();
		}

	}

	/**
	 * Runs the agent served by the current test.
	 */
	static final class ServedAgent implements AgentExecutor {

		private volatile AgentExecutor delegate;

		void serve(Agent<List<Part<?>>, List<Artifact>> agent) {
			this.delegate = AgentExecutorAdapter.builder(agent).build();
		}

		@Override
		public void execute(RequestContext context, AgentEmitter emitter) throws A2AError {
			delegate().execute(context, emitter);
		}

		@Override
		public void cancel(RequestContext context, AgentEmitter emitter) throws A2AError {
			delegate().cancel(context, emitter);
		}

		private AgentExecutor delegate() {
			AgentExecutor current = this.delegate;
			Assert.state(current != null, "No agent served");
			return current;
		}

	}

	/**
	 * An in-memory A2A request handler, with longer timeouts than the SDK defaults.
	 */
	static final class TestRequestHandler implements AutoCloseable {

		private final MainEventBusProcessor eventBusProcessor;

		private final DefaultRequestHandler requestHandler;

		TestRequestHandler(AgentExecutor agentExecutor, ExecutorService executor) {
			InMemoryTaskStore taskStore = new InMemoryTaskStore();
			MainEventBus eventBus = new MainEventBus();
			InMemoryQueueManager queueManager = new InMemoryQueueManager(taskStore, eventBus);
			// Push notifications are not under test: a no-op sender is enough
			this.eventBusProcessor = new MainEventBusProcessor(eventBus, taskStore, (event, task) -> {
			}, queueManager);
			this.requestHandler = DefaultRequestHandler.builder()
				.agentExecutor(agentExecutor)
				.taskStore(taskStore)
				.queueManager(queueManager)
				.mainEventBusProcessor(this.eventBusProcessor)
				.executor(executor)
				.eventConsumerExecutor(executor)
				.authorizationRequired(false)
				.pushNotificationsEnabled(false)
				.build();
			// The SDK builder hard-codes timeouts of 5 and 2 seconds, too short for a
			// cold JVM
			setTimeout("agentCompletionTimeoutSeconds", 120);
			setTimeout("consumptionCompletionTimeoutSeconds", 10);
		}

		RequestHandler requestHandler() {
			return this.requestHandler;
		}

		@Override
		public void close() {
			// Its thread would otherwise outlive the server, and stop() is not public
			Method stop = ReflectionUtils.findMethod(MainEventBusProcessor.class, "stop");
			Assert.state(stop != null, "No method stop() in MainEventBusProcessor");
			ReflectionUtils.makeAccessible(stop);
			ReflectionUtils.invokeMethod(stop, this.eventBusProcessor);
		}

		private void setTimeout(String name, int seconds) {
			Field timeout = ReflectionUtils.findField(DefaultRequestHandler.class, name);
			Assert.state(timeout != null, () -> "No field " + name + " in DefaultRequestHandler");
			ReflectionUtils.makeAccessible(timeout);
			ReflectionUtils.setField(timeout, this.requestHandler, seconds);
		}

	}

	enum Transport {

		JSONRPC(TransportProtocol.JSONRPC), HTTP_JSON(TransportProtocol.HTTP_JSON), GRPC(TransportProtocol.GRPC);

		private final TransportProtocol protocol;

		Transport(TransportProtocol protocol) {
			this.protocol = protocol;
		}

	}

}
