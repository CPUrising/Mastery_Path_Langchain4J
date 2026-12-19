package com.masterypath.learning.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Entity
@Table(name = "chat_attachment")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChatAttachment {
    @Id
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "message_id", nullable = false)
    private ChatMessage message;

    private int position;
    private String filename;
    private String contentType;
    @Column(nullable = false)
    private byte[] bytes;

    public ChatAttachment(String filename, String contentType, byte[] bytes) {
        this.id = UUID.randomUUID().toString();
        this.filename = filename;
        this.contentType = contentType;
        this.bytes = bytes;
    }

    public void attachTo(ChatMessage message, int position) {
        this.message = message;
        this.position = position;
    }
}
