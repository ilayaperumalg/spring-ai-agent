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

package org.springframework.ai.agent.a2a.server.httpjson;

import org.a2aproject.sdk.server.ServerCallContext;
import org.a2aproject.sdk.server.util.sse.SseFormatter;
import org.a2aproject.sdk.spec.TransportProtocol;
import org.a2aproject.sdk.transport.rest.context.RestContextKeys;
import org.a2aproject.sdk.transport.rest.handler.RestHandler;
import org.a2aproject.sdk.transport.rest.handler.RestHandler.HTTPRestResponse;
import org.a2aproject.sdk.transport.rest.handler.RestHandler.HTTPRestStreamingResponse;
import org.jspecify.annotations.Nullable;

import org.springframework.ai.agent.a2a.server.http.A2AHttpSupport;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The A2A HTTP+JSON (REST) endpoints.
 *
 * @author Ilayaperumal Gopinathan
 */
@RestController
public class HttpJsonController {

	private static final String NO_TENANT = "";

	private final RestHandler restHandler;

	public HttpJsonController(RestHandler restHandler) {
		this.restHandler = restHandler;
	}

	@PostMapping("/message:send")
	public Object sendMessage(@RequestBody String body, @RequestHeader HttpHeaders headers) {
		return respond(this.restHandler.sendMessage(context(headers, "SendMessage"), NO_TENANT, body));
	}

	@PostMapping("/message:stream")
	public Object sendStreamingMessage(@RequestBody String body, @RequestHeader HttpHeaders headers) {
		return respond(
				this.restHandler.sendStreamingMessage(context(headers, "SendStreamingMessage"), NO_TENANT, body));
	}

	@GetMapping("/tasks/{taskId}")
	public Object getTask(@PathVariable String taskId, @RequestParam(required = false) @Nullable Integer historyLength,
			@RequestHeader HttpHeaders headers) {
		return respond(this.restHandler.getTask(context(headers, "GetTask"), NO_TENANT, taskId, historyLength));
	}

	@PostMapping("/tasks/{taskId}:cancel")
	public Object cancelTask(@PathVariable String taskId, @RequestBody(required = false) @Nullable String body,
			@RequestHeader HttpHeaders headers) {
		return respond(this.restHandler.cancelTask(context(headers, "CancelTask"), NO_TENANT,
				(body != null) ? body : "{}", taskId));
	}

	@PostMapping("/tasks/{taskId}:subscribe")
	public Object subscribeToTask(@PathVariable String taskId, @RequestHeader HttpHeaders headers) {
		return respond(this.restHandler.subscribeToTask(context(headers, "SubscribeToTask"), NO_TENANT, taskId));
	}

	@GetMapping("/tasks")
	public Object listTasks(@RequestParam(required = false) @Nullable String contextId,
			@RequestParam(required = false) @Nullable String status,
			@RequestParam(required = false) @Nullable Integer pageSize,
			@RequestParam(required = false) @Nullable String pageToken,
			@RequestParam(required = false) @Nullable Integer historyLength,
			@RequestParam(required = false) @Nullable String statusTimestampAfter,
			@RequestParam(required = false) @Nullable Boolean includeArtifacts, @RequestHeader HttpHeaders headers) {
		return respond(this.restHandler.listTasks(context(headers, "ListTasks"), NO_TENANT, contextId, status, pageSize,
				pageToken, historyLength, statusTimestampAfter, includeArtifacts));
	}

	@PostMapping("/tasks/{taskId}/pushNotificationConfigs")
	public Object createTaskPushNotificationConfiguration(@PathVariable String taskId, @RequestBody String body,
			@RequestHeader HttpHeaders headers) {
		return respond(this.restHandler.createTaskPushNotificationConfiguration(
				context(headers, "CreateTaskPushNotificationConfig"), NO_TENANT, body, taskId));
	}

	@GetMapping("/tasks/{taskId}/pushNotificationConfigs/{configId}")
	public Object getTaskPushNotificationConfiguration(@PathVariable String taskId, @PathVariable String configId,
			@RequestHeader HttpHeaders headers) {
		return respond(this.restHandler.getTaskPushNotificationConfiguration(
				context(headers, "GetTaskPushNotificationConfig"), NO_TENANT, taskId, configId));
	}

	@GetMapping({ "/tasks/{taskId}/pushNotificationConfigs", "/tasks/{taskId}/pushNotificationConfigs/" })
	public Object listTaskPushNotificationConfigurations(@PathVariable String taskId,
			@RequestParam(defaultValue = "0") int pageSize, @RequestParam(defaultValue = "") String pageToken,
			@RequestHeader HttpHeaders headers) {
		return respond(this.restHandler.listTaskPushNotificationConfigurations(
				context(headers, "ListTaskPushNotificationConfigs"), NO_TENANT, taskId, pageSize, pageToken));
	}

	@DeleteMapping("/tasks/{taskId}/pushNotificationConfigs/{configId}")
	public Object deleteTaskPushNotificationConfiguration(@PathVariable String taskId, @PathVariable String configId,
			@RequestHeader HttpHeaders headers) {
		return respond(this.restHandler.deleteTaskPushNotificationConfiguration(
				context(headers, "DeleteTaskPushNotificationConfig"), NO_TENANT, taskId, configId));
	}

	@GetMapping("/extendedAgentCard")
	public Object getExtendedAgentCard(@RequestHeader HttpHeaders headers) {
		return respond(this.restHandler.getExtendedAgentCard(context(headers, "GetExtendedAgentCard"), NO_TENANT));
	}

	private static ServerCallContext context(HttpHeaders headers, String method) {
		ServerCallContext context = A2AHttpSupport.callContext(headers, TransportProtocol.HTTP_JSON);
		context.getState().put(RestContextKeys.METHOD_NAME_KEY, method);
		return context;
	}

	private static Object respond(HTTPRestResponse response) {
		if (response instanceof HTTPRestStreamingResponse streaming) {
			return A2AHttpSupport.eventStream(streaming.getPublisher(), SseFormatter::formatJsonAsSSE);
		}
		ResponseEntity.BodyBuilder builder = ResponseEntity.status(response.getStatusCode());
		String contentType = response.getContentType();
		if (contentType != null && !contentType.isEmpty()) {
			builder.contentType(MediaType.parseMediaType(contentType));
		}
		return builder.body(response.getBody());
	}

}
