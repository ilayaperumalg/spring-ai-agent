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

package org.springframework.ai.agent.a2a.server.http;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Flow;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;

import org.a2aproject.sdk.common.A2AHeaders;
import org.a2aproject.sdk.server.ServerCallContext;
import org.a2aproject.sdk.server.auth.UnauthenticatedUser;
import org.a2aproject.sdk.server.extensions.A2AExtensions;
import org.a2aproject.sdk.spec.TransportProtocol;
import org.jspecify.annotations.Nullable;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;

/**
 * Support shared by the A2A HTTP controllers.
 *
 * @author Ilayaperumal Gopinathan
 */
public final class A2AHttpSupport {

	// The key of the headers in the state of the call context, the same for the
	// JSON-RPC and HTTP+JSON bindings of the SDK
	private static final String HEADERS_KEY = "headers";

	private static final MediaType EVENT_TEXT = new MediaType(MediaType.TEXT_PLAIN, StandardCharsets.UTF_8);

	private A2AHttpSupport() {
	}

	/**
	 * Create the call context of a request.
	 */
	public static ServerCallContext callContext(HttpHeaders headers, TransportProtocol transport) {
		Map<String, Object> state = new HashMap<>();
		state.put(HEADERS_KEY, headers.toSingleValueMap());
		state.put(ServerCallContext.TRANSPORT_KEY, transport);
		// TODO: Add support for authenticated users
		return new ServerCallContext(UnauthenticatedUser.INSTANCE, state,
				A2AExtensions.getRequestedExtensions(headers.getOrEmpty(A2AHeaders.A2A_EXTENSIONS)),
				headers.getFirst(A2AHeaders.A2A_VERSION));
	}

	/**
	 * Answer a stream with server-sent events.
	 */
	public static <T> ResponseEntity<ResponseBodyEmitter> eventStream(Flow.Publisher<T> events,
			BiFunction<T, Long, String> formatter) {
		// No timeout: the agent may be waiting for a model
		ResponseBodyEmitter emitter = new ResponseBodyEmitter(0L);
		AtomicLong eventId = new AtomicLong();
		AtomicReference<Flow.@Nullable Subscription> subscription = new AtomicReference<>();
		Runnable cancel = () -> {
			Flow.Subscription current = subscription.get();
			if (current != null) {
				current.cancel();
			}
		};
		emitter.onCompletion(cancel);
		emitter.onError(ex -> cancel.run());
		events.subscribe(new Flow.Subscriber<>() {

			@Override
			public void onSubscribe(Flow.Subscription flowSubscription) {
				subscription.set(flowSubscription);
				flowSubscription.request(Long.MAX_VALUE);
			}

			@Override
			public void onNext(T item) {
				try {
					emitter.send(formatter.apply(item, eventId.getAndIncrement()), EVENT_TEXT);
				}
				catch (Exception ex) {
					emitter.completeWithError(ex);
				}
			}

			@Override
			public void onError(Throwable throwable) {
				emitter.completeWithError(throwable);
			}

			@Override
			public void onComplete() {
				emitter.complete();
			}

		});
		return ResponseEntity.ok().contentType(MediaType.TEXT_EVENT_STREAM).body(emitter);
	}

}
