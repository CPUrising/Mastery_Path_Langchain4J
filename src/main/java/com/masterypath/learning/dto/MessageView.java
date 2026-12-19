package com.masterypath.learning.dto;

import java.util.List;

public record MessageView(String role, String content, String createdAt, List<AttachmentView> attachments) {
}
