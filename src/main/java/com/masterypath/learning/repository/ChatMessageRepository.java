package com.masterypath.learning.repository;

import com.masterypath.learning.entity.ChatMessage;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    List<ChatMessage> findBySessionIdOrderByIdAsc(String sessionId);

    List<ChatMessage> findTop4BySessionIdAndRoleOrderByIdDesc(String sessionId, String role);

    void deleteBySessionId(String sessionId);
}
