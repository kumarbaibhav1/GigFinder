package com.gigfinder.security;

import org.junit.jupiter.api.Test;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import java.security.Principal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WebSocketAuthInterceptorTest {

    private static final Principal USER_42 = new UsernamePasswordAuthenticationToken("42", null, List.of());

    @Test
    void userMaySubscribeToOwnTopic() {
        assertDoesNotThrow(() -> WebSocketAuthInterceptor.checkSubscription(USER_42, "/topic/user/42"));
    }

    @Test
    void userMayNotSubscribeToSomeoneElsesTopic() {
        assertThrows(MessageDeliveryException.class,
                () -> WebSocketAuthInterceptor.checkSubscription(USER_42, "/topic/user/7"));
        assertThrows(MessageDeliveryException.class,
                () -> WebSocketAuthInterceptor.checkSubscription(USER_42, "/topic/user/420"));
        assertThrows(MessageDeliveryException.class,
                () -> WebSocketAuthInterceptor.checkSubscription(USER_42, "/topic/user/42/../7"));
    }

    @Test
    void anonymousConnectionsCannotSubscribe() {
        assertThrows(MessageDeliveryException.class,
                () -> WebSocketAuthInterceptor.checkSubscription(null, "/topic/user/42"));
    }
}
