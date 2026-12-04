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

package org.springframework.ai.agent.a2a.server.jsonrpc;

import java.util.concurrent.Flow;

import com.google.gson.JsonSyntaxException;
import com.google.protobuf.MessageOrBuilder;
import org.a2aproject.sdk.grpc.utils.JSONRPCUtils;
import org.a2aproject.sdk.grpc.utils.ProtoUtils;
import org.a2aproject.sdk.jsonrpc.common.json.IdJsonMappingException;
import org.a2aproject.sdk.jsonrpc.common.json.InvalidParamsJsonMappingException;
import org.a2aproject.sdk.jsonrpc.common.json.JsonMappingException;
import org.a2aproject.sdk.jsonrpc.common.json.JsonProcessingException;
import org.a2aproject.sdk.jsonrpc.common.json.MethodNotFoundJsonMappingException;
import org.a2aproject.sdk.jsonrpc.common.wrappers.A2AErrorResponse;
import org.a2aproject.sdk.jsonrpc.common.wrappers.A2ARequest;
import org.a2aproject.sdk.jsonrpc.common.wrappers.A2AResponse;
import org.a2aproject.sdk.jsonrpc.common.wrappers.CancelTaskRequest;
import org.a2aproject.sdk.jsonrpc.common.wrappers.CancelTaskResponse;
import org.a2aproject.sdk.jsonrpc.common.wrappers.CreateTaskPushNotificationConfigRequest;
import org.a2aproject.sdk.jsonrpc.common.wrappers.CreateTaskPushNotificationConfigResponse;
import org.a2aproject.sdk.jsonrpc.common.wrappers.DeleteTaskPushNotificationConfigRequest;
import org.a2aproject.sdk.jsonrpc.common.wrappers.DeleteTaskPushNotificationConfigResponse;
import org.a2aproject.sdk.jsonrpc.common.wrappers.GetExtendedAgentCardRequest;
import org.a2aproject.sdk.jsonrpc.common.wrappers.GetExtendedAgentCardResponse;
import org.a2aproject.sdk.jsonrpc.common.wrappers.GetTaskPushNotificationConfigRequest;
import org.a2aproject.sdk.jsonrpc.common.wrappers.GetTaskPushNotificationConfigResponse;
import org.a2aproject.sdk.jsonrpc.common.wrappers.GetTaskRequest;
import org.a2aproject.sdk.jsonrpc.common.wrappers.GetTaskResponse;
import org.a2aproject.sdk.jsonrpc.common.wrappers.ListTaskPushNotificationConfigsRequest;
import org.a2aproject.sdk.jsonrpc.common.wrappers.ListTaskPushNotificationConfigsResponse;
import org.a2aproject.sdk.jsonrpc.common.wrappers.ListTasksRequest;
import org.a2aproject.sdk.jsonrpc.common.wrappers.ListTasksResponse;
import org.a2aproject.sdk.jsonrpc.common.wrappers.NonStreamingJSONRPCRequest;
import org.a2aproject.sdk.jsonrpc.common.wrappers.SendMessageRequest;
import org.a2aproject.sdk.jsonrpc.common.wrappers.SendMessageResponse;
import org.a2aproject.sdk.jsonrpc.common.wrappers.SendStreamingMessageRequest;
import org.a2aproject.sdk.jsonrpc.common.wrappers.SendStreamingMessageResponse;
import org.a2aproject.sdk.jsonrpc.common.wrappers.SubscribeToTaskRequest;
import org.a2aproject.sdk.server.ServerCallContext;
import org.a2aproject.sdk.spec.A2AError;
import org.a2aproject.sdk.spec.InternalError;
import org.a2aproject.sdk.spec.InvalidParamsError;
import org.a2aproject.sdk.spec.InvalidRequestError;
import org.a2aproject.sdk.spec.JSONParseError;
import org.a2aproject.sdk.spec.MethodNotFoundError;
import org.a2aproject.sdk.spec.TransportProtocol;
import org.a2aproject.sdk.spec.UnsupportedOperationError;
import org.a2aproject.sdk.transport.jsonrpc.context.JSONRPCContextKeys;
import org.a2aproject.sdk.transport.jsonrpc.handler.JSONRPCHandler;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.jspecify.annotations.Nullable;

import org.springframework.http.MediaType;
import org.springframework.web.servlet.function.RequestPredicates;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerRequest;
import org.springframework.web.servlet.function.ServerResponse;

/**
 * The A2A JSON-RPC endpoint.
 *
 * @author Ilayaperumal Gopinathan
 * @author Christian Tzolov
 * @author Thorben Janssen
 */
public final class JsonRpcRouter {

	private static final Log logger = LogFactory.getLog(JsonRpcRouter.class);

	private final JSONRPCHandler jsonRpcHandler;

	private JsonRpcRouter(JSONRPCHandler jsonRpcHandler) {
		this.jsonRpcHandler = jsonRpcHandler;
	}

	/**
	 * Create the routes of the endpoints, delegating to the given handler.
	 */
	public static RouterFunction<ServerResponse> routerFunction(JSONRPCHandler jsonRpcHandler) {
		JsonRpcRouter router = new JsonRpcRouter(jsonRpcHandler);
		return RouterFunctions.route()
			.POST("/", RequestPredicates.contentType(MediaType.APPLICATION_JSON), router::handleRequest)
			.build();
	}

	private ServerResponse handleRequest(ServerRequest serverRequest) throws Exception {
		String body = serverRequest.body(String.class);
		ServerCallContext context = A2AHttpSupport.callContext(serverRequest.headers().asHttpHeaders(),
				TransportProtocol.JSONRPC);
		// Declared outside the try block, so that errors after parsing keep the request
		// id
		A2ARequest<?> request = null;
		try {
			request = JSONRPCUtils.parseRequestBody(body, null);
			context.getState().put(JSONRPCContextKeys.METHOD_NAME_KEY, request.getMethod());
			if (request instanceof NonStreamingJSONRPCRequest<?> nonStreamingRequest) {
				return json(serializeResponse(processRequest(nonStreamingRequest, context)));
			}
			Flow.Publisher<SendStreamingMessageResponse> events = processStreamingRequest(request, context);
			if (events == null) {
				return json(serializeResponse(new A2AErrorResponse(request.getId(), new UnsupportedOperationError())));
			}
			return A2AHttpSupport.eventStream(events, JsonRpcRouter::serializeResponse);
		}
		catch (A2AError ex) {
			return json(serializeResponse(new A2AErrorResponse(requestId(request), ex)));
		}
		catch (InvalidParamsJsonMappingException ex) {
			return json(serializeResponse(
					new A2AErrorResponse(ex.getId(), new InvalidParamsError(null, ex.getMessage(), null))));
		}
		catch (MethodNotFoundJsonMappingException ex) {
			return json(serializeResponse(
					new A2AErrorResponse(ex.getId(), new MethodNotFoundError(null, ex.getMessage(), null))));
		}
		catch (IdJsonMappingException ex) {
			return json(serializeResponse(
					new A2AErrorResponse(ex.getId(), new InvalidRequestError(null, ex.getMessage(), null))));
		}
		catch (JsonMappingException ex) {
			return json(serializeResponse(new A2AErrorResponse(new InvalidRequestError(null, ex.getMessage(), null))));
		}
		catch (JsonSyntaxException | JsonProcessingException ex) {
			return json(serializeResponse(new A2AErrorResponse(new JSONParseError(String.valueOf(ex.getMessage())))));
		}
		catch (RuntimeException ex) {
			logger.error("Unexpected error processing A2A request", ex);
			return json(
					serializeResponse(new A2AErrorResponse(requestId(request), new InternalError("Internal error"))));
		}
	}

	private static @Nullable Object requestId(@Nullable A2ARequest<?> request) {
		return (request != null) ? request.getId() : null;
	}

	private A2AResponse<?> processRequest(NonStreamingJSONRPCRequest<?> request, ServerCallContext context) {
		if (request instanceof SendMessageRequest req) {
			return this.jsonRpcHandler.onMessageSend(req, context);
		}
		if (request instanceof GetTaskRequest req) {
			return this.jsonRpcHandler.onGetTask(req, context);
		}
		if (request instanceof CancelTaskRequest req) {
			return this.jsonRpcHandler.onCancelTask(req, context);
		}
		if (request instanceof ListTasksRequest req) {
			return this.jsonRpcHandler.onListTasks(req, context);
		}
		if (request instanceof CreateTaskPushNotificationConfigRequest req) {
			return this.jsonRpcHandler.setPushNotificationConfig(req, context);
		}
		if (request instanceof GetTaskPushNotificationConfigRequest req) {
			return this.jsonRpcHandler.getPushNotificationConfig(req, context);
		}
		if (request instanceof ListTaskPushNotificationConfigsRequest req) {
			return this.jsonRpcHandler.listPushNotificationConfigs(req, context);
		}
		if (request instanceof DeleteTaskPushNotificationConfigRequest req) {
			return this.jsonRpcHandler.deletePushNotificationConfig(req, context);
		}
		if (request instanceof GetExtendedAgentCardRequest req) {
			return this.jsonRpcHandler.onGetExtendedCardRequest(req, context);
		}
		return new A2AErrorResponse(request.getId(), new UnsupportedOperationError());
	}

	private Flow.@Nullable Publisher<SendStreamingMessageResponse> processStreamingRequest(A2ARequest<?> request,
			ServerCallContext context) {
		if (request instanceof SendStreamingMessageRequest req) {
			return this.jsonRpcHandler.onMessageSendStream(req, context);
		}
		if (request instanceof SubscribeToTaskRequest req) {
			return this.jsonRpcHandler.onSubscribeToTask(req, context);
		}
		return null;
	}

	private static ServerResponse json(String body) {
		return ServerResponse.ok().contentType(MediaType.APPLICATION_JSON).body(body);
	}

	private static String serializeResponse(A2AResponse<?> response) {
		if (response.getError() != null) {
			return JSONRPCUtils.toJsonRPCErrorResponse(response.getId(), response.getError());
		}
		return JSONRPCUtils.toJsonRPCResultResponse(response.getId(), toProto(response));
	}

	private static MessageOrBuilder toProto(A2AResponse<?> response) {
		if (response instanceof SendMessageResponse r) {
			return ProtoUtils.ToProto.taskOrMessage(r.getResult());
		}
		if (response instanceof GetTaskResponse r) {
			return ProtoUtils.ToProto.task(r.getResult());
		}
		if (response instanceof CancelTaskResponse r) {
			return ProtoUtils.ToProto.task(r.getResult());
		}
		if (response instanceof ListTasksResponse r) {
			return ProtoUtils.ToProto.listTasksResult(r.getResult());
		}
		if (response instanceof CreateTaskPushNotificationConfigResponse r) {
			return ProtoUtils.ToProto.createTaskPushNotificationConfigResponse(r.getResult());
		}
		if (response instanceof GetTaskPushNotificationConfigResponse r) {
			return ProtoUtils.ToProto.getTaskPushNotificationConfigResponse(r.getResult());
		}
		if (response instanceof ListTaskPushNotificationConfigsResponse r) {
			return ProtoUtils.ToProto.listTaskPushNotificationConfigsResponse(r.getResult());
		}
		if (response instanceof DeleteTaskPushNotificationConfigResponse) {
			return com.google.protobuf.Empty.getDefaultInstance();
		}
		if (response instanceof GetExtendedAgentCardResponse r) {
			return ProtoUtils.ToProto.getExtendedCardResponse(r.getResult());
		}
		if (response instanceof SendStreamingMessageResponse r) {
			return ProtoUtils.ToProto.taskOrMessageStream(r.getResult());
		}
		throw new IllegalArgumentException("Unknown response type: " + response.getClass().getName());
	}

}
