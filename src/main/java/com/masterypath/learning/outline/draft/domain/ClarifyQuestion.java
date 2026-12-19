package com.masterypath.learning.outline.draft.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/** 大纲澄清问题：field 用于回传答案，options 为空时前端渲染文本输入。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ClarifyQuestion(String field, String prompt, List<String> options) {
}
