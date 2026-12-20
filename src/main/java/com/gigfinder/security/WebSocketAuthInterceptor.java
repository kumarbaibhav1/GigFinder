package com.gigfinder.security;

import com.gigfinder.model.User;
import com.gigfinder.repository.UserRepository;
import com.gigfinder.util.JwtUtil;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.List;

/**
 * Real-time notifications go to /topic/user/{userId}. The browser can't send headers on
 * the SockJS handshake, so the JWT travels in the STOMP CONNECT frame instead
 * ("Authorization: Bearer ..."), and each user may subscribe only to their own topic.
 */
@Component
@RequiredArgsConstructor
public class WebSocketAuthInterceptor implements ChannelInterceptor {

    static final String USER_TOPIC_PREFIX = "/topic/user/";

    private final JwtUtil jwtUtil;
    private final UserRepository userRepository;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }

        if (accessor.getCommand() == StompCommand.CONNECT) {
            accessor.setUser(authenticate(accessor.getFirstNativeHeader("Authorization")));
        } else if (accessor.getCommand() == StompCommand.SUBSCRIBE) {
            checkSubscription(accessor.getUser(), accessor.getDestination());
        } else if (accessor.getCommand() == StompCommand.SEND) {
            // Nothing handles client-sent messages; refuse them rather than relay them.
            throw new MessageDeliveryException("Sending messages is not supported");
        }
        return message;
    }

    private Principal authenticate(String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            throw new MessageDeliveryException("Missing token");
        }
        try {
            String token = authHeader.substring(7);
            String email = jwtUtil.extractUsername(token);
            User user = userRepository.findByEmail(email)
                    .orElseThrow(() -> new MessageDeliveryException("Unknown user"));
            if (Boolean.TRUE.equals(user.getBanned())) {
                throw new MessageDeliveryException("Account suspended");
            }
            // The principal's name is the user id, which is what topic names use.
            return new UsernamePasswordAuthenticationToken(String.valueOf(user.getId()), null, List.of());
        } catch (JwtException | IllegalArgumentException e) {
            throw new MessageDeliveryException("Invalid token");
        }
    }

    static void checkSubscription(Principal user, String destination) {
        if (user == null) {
            throw new MessageDeliveryException("Not authenticated");
        }
        if (destination == null || !destination.equals(USER_TOPIC_PREFIX + user.getName())) {
            throw new MessageDeliveryException("You can only subscribe to your own notifications");
        }
    }
}
