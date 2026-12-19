package com.masterypath.learning.repository;

import com.masterypath.learning.entity.ChatAttachment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ChatAttachmentRepository extends JpaRepository<ChatAttachment, String> {
    interface AttachmentSummary {
        Long getMessageId();
        String getId();
        String getFilename();
        String getContentType();
    }

    @Query("""
            select a.message.id as messageId, a.id as id, a.filename as filename, a.contentType as contentType
            from ChatAttachment a where a.message.sessionId = :sessionId
            order by a.message.id, a.position
            """)
    List<AttachmentSummary> listMetadata(String sessionId);

    Optional<ChatAttachment> findByIdAndMessageSessionId(String id, String sessionId);
}
