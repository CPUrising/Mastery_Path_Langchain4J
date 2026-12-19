package com.masterypath.chat;

import com.masterypath.learning.entity.ChatAttachment;
import com.masterypath.learning.rag.DocumentTextExtractor;
import dev.langchain4j.data.message.Content;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.TextContent;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Component
@RequiredArgsConstructor
class ChatUploads {
    private static final int MAX_FILES = 3;
    private static final long MAX_TOTAL_BYTES = 10L * 1024 * 1024;
    private static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;
    private static final int MAX_IMAGE_PIXELS = 16_000_000;
    private static final int MAX_DOCUMENT_CHARACTERS = 12_000;
    private static final Set<String> IMAGES = Set.of("jpg", "jpeg", "png");
    private static final Set<String> DOCUMENTS = Set.of("txt", "md", "markdown", "pdf");

    record Prepared(List<ChatAttachment> files, List<Content> content, boolean hasImage) {}

    private final DocumentTextExtractor documents;

    Prepared prepare(List<MultipartFile> uploads) {
        if (uploads.size() > MAX_FILES) throw invalid("每条消息最多添加 3 个附件。");
        if (uploads.stream().mapToLong(MultipartFile::getSize).sum() > MAX_TOTAL_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "附件合计不能超过 10 MB。");
        }
        List<ChatAttachment> files = new ArrayList<>();
        List<Content> content = new ArrayList<>();
        boolean hasImage = false;
        int remaining = MAX_DOCUMENT_CHARACTERS;
        for (MultipartFile file : uploads) {
            if (file.isEmpty()) throw invalid("附件内容为空。");
            String filename = cleanFilename(file.getOriginalFilename());
            String extension = filename.substring(filename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
            if (!(IMAGES.contains(extension) || DOCUMENTS.contains(extension))) {
                throw invalid("请添加 PNG、JPG、PDF、TXT 或 Markdown 文件。");
            }
            if (IMAGES.contains(extension) && file.getSize() > MAX_IMAGE_BYTES) {
                throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "单张图片不能超过 5 MB。");
            }
            byte[] bytes = read(file);
            if (IMAGES.contains(extension)) {
                String type = imageType(bytes, extension);
                files.add(new ChatAttachment(filename, type, bytes));
                content.add(TextContent.from("图片附件 " + filename));
                content.add(ImageContent.from(Base64.getEncoder().encodeToString(bytes), type));
                hasImage = true;
            } else {
                String document = documents.extract(file).text();
                if (document.length() > remaining) {
                    throw invalid("文档文字合计超过 12,000 字符。请截取相关页或上传到资料库。");
                }
                remaining -= document.length();
                files.add(new ChatAttachment(filename, "pdf".equals(extension) ? "application/pdf" : "text/plain", bytes));
                content.add(TextContent.from("文档附件 " + filename + "\n" + document));
            }
        }
        return new Prepared(List.copyOf(files), List.copyOf(content), hasImage);
    }

    private static String cleanFilename(String original) {
        if (original == null) throw invalid("附件缺少文件名。");
        String path = original.replace('\\', '/');
        String name = path.substring(path.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}\\p{Cf}]", "").strip();
        if (name.length() > 200 || name.lastIndexOf('.') <= 0) throw invalid("附件文件名无效或过长。");
        return name;
    }

    private static byte[] read(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw invalid("无法读取附件，请重新选择文件。");
        }
    }

    private static String imageType(byte[] bytes, String extension) {
        try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw invalid("无法读取图片，请添加有效的 PNG 或 JPG。");
            ImageReader reader = readers.next();
            try {
                reader.setInput(stream, true, true);
                boolean png = "png".equals(extension);
                if (!reader.getFormatName().equalsIgnoreCase(png ? "png" : "jpeg")) {
                    throw invalid("图片内容与文件扩展名不符。");
                }
                if ((long) reader.getWidth(0) * reader.getHeight(0) > MAX_IMAGE_PIXELS) {
                    throw invalid("图片分辨率太大，请裁剪或缩小后再试。");
                }
                reader.read(0).flush();
                return png ? "image/png" : "image/jpeg";
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            throw invalid("图片已损坏或无法读取。");
        }
    }

    private static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
