package com.example.employee_service_mama.service;

import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class WebSocketService {

    private final SimpMessagingTemplate messagingTemplate;

    public void sendMessage(String destination, Object payload) {
        // sends to /topic/announcement/{userId}
        messagingTemplate.convertAndSend(destination, payload);
    }
}
