const openingCoaches = new Map();
const coachResults = { correct: "正确", partial: "部分正确", incorrect: "错误" };

function requestCoachRun(pathId, pointId) {
  return api("/api/coach/runs", {
    method: "POST",
    body: JSON.stringify({ pathId, knowledgePointId: pointId, defer: true })
  });
}

async function startCoach(pointId, dueReview = false) {
  const pathId = state.pathId;
  if (!pathId) return;
  const existing = state.cards.get(pointId);
  if (existing) {
    $("chat-stack").appendChild(existing.element);
    restack();
    return;
  }
  const key = `${pathId}/${pointId}`;
  if (openingCoaches.has(key)) return openingCoaches.get(key);

  const open = (async () => {
    try {
      const query = new URLSearchParams({ pathId, knowledgePointId: pointId });
      let latest = await api(`/api/coach/runs/latest?${query}`);
      if (state.pathId !== pathId) return;
      // 上次学习可能停在已判分的回顾页。到期复习时先结算上一轮，再打开可作答的题。
      if (dueReview && latest?.pendingAttempt) {
        latest = await api(`/api/coach/runs/${latest.id}/advance`, { method: "POST" });
      }
      if (dueReview && latest && ["COMPLETED", "STOPPED", "FAILED"].includes(latest.status)) {
        latest = null;
      }
      if (state.pathId !== pathId) return;
      const run = latest || await requestCoachRun(pathId, pointId);
      if (state.pathId !== pathId) return;
      const card = createCoachCard(run);
      state.cards.set(pointId, card);
      $("chat-stack").appendChild(card.element);
      $("path-body").classList.add("chat-open");
      restack();
      loadCoachHistory(card);
      if (!latest && run.status === "RUNNING") advanceCoach(card);
    } catch (error) {
      toast(`打开学习教练失败：${error.message}`);
    }
  })();
  openingCoaches.set(key, open);
  try {
    await open;
  } finally {
    openingCoaches.delete(key);
  }
}

function createCoachCard(run) {
  const element = el("article", "chat-card coach-card");
  const head = el("header", "chat-head");
  const avatar = el("div", "chat-avatar");
  avatar.appendChild(iconEl("bot"));
  const titleWrap = el("div", "chat-title-wrap");
  const eyebrow = el("div", "chat-eyebrow", "AI 学习教练 ");
  const status = el("span", "coach-status");
  eyebrow.appendChild(status);
  titleWrap.append(eyebrow, el("h2", "chat-title", run.knowledgePointTitle));
  const close = iconButton("icon-btn chat-close", "x", "关闭");
  head.append(avatar, titleWrap, close);

  const progress = el("div", "coach-progress");
  const timeline = el("div", "coach-timeline");
  const steps = el("div", "coach-steps");
  const practice = el("div", "coach-practice");
  const messages = el("div", "coach-messages");
  timeline.append(steps, messages, practice);
  const actions = el("div", "coach-actions");

  const form = el("form", "chat-composer");
  const selectedFiles = el("div", "coach-attachment-list");
  selectedFiles.hidden = true;
  selectedFiles.setAttribute("aria-label", "待发送的附件");
  const composerRow = el("div", "coach-composer-row");
  const fileInput = el("input");
  fileInput.type = "file";
  fileInput.multiple = true;
  fileInput.accept = ".png,.jpg,.jpeg,.pdf,.txt,.md,.markdown";
  fileInput.hidden = true;
  const attach = iconButton("icon-btn coach-attach", "paperclip", "添加附件");
  const textarea = el("textarea");
  textarea.rows = 1;
  textarea.maxLength = 4000;
  textarea.setAttribute("aria-label", "向学习教练提问");
  const send = el("button", "primary chat-send");
  send.type = "submit";
  send.append(iconEl("send"), document.createTextNode("发送"));
  composerRow.append(attach, textarea, send);
  form.append(fileInput, selectedFiles, composerRow);
  element.append(head, progress, timeline, actions, form);

  const card = {
    run, element, status, progress, timeline, steps, practice, messages, actions, textarea, send,
    attach, selectedFiles, pendingFiles: [], sending: false, updating: false, questionHistory: []
  };
  attach.addEventListener("click", () => fileInput.click());
  fileInput.addEventListener("change", () => {
    addCoachAttachments(card, [...fileInput.files]);
    fileInput.value = "";
    textarea.focus();
  });
  textarea.addEventListener("paste", (event) => {
    const images = [...(event.clipboardData?.files || [])].filter((file) => file.type.startsWith("image/"));
    if (!images.length) return;
    event.preventDefault();
    addCoachAttachments(card, images);
  });
  close.addEventListener("click", () => closeCard(card));
  form.addEventListener("submit", (event) => {
    event.preventDefault();
    sendCoachMessage(card);
  });
  textarea.addEventListener("keydown", (event) => {
    if (event.key === "Enter" && !event.shiftKey && !event.isComposing && event.keyCode !== 229) {
      event.preventDefault();
      if (!card.sending) form.requestSubmit();
    }
  });
  renderCoachRun(card);
  return card;
}

function coachButton(label, kind, handler) {
  const button = el("button", kind, label);
  button.type = "button";
  button.addEventListener("click", handler);
  return button;
}

function renderCoachRun(card) {
  const run = card.run;
  const status = run.pendingAttempt ? "WAITING_REVIEW" : run.status;
  card.textarea.placeholder = status === "WAITING_ANSWER" && run.stepCount < run.maxSteps
    ? "问教练，或粘贴截图和附件一起发…"
    : "向教练提问，支持粘贴截图…";
  card.status.className = `coach-status ${COACH_STATUS_CLASS[status]}`;
  card.status.textContent = COACH_STATUS_LABEL[status];

  const goal = el("div", "coach-goal");
  const mastery = Math.round(run.masteryCurrent * 100);
  goal.append(el("span", "", `目标掌握度 ${Math.round(run.masteryTarget * 100)}%`),
    el("span", "", `${mastery}%`));
  const bar = el("div", "coach-bar");
  const fill = el("div", "coach-bar-fill");
  fill.style.width = `${mastery}%`;
  bar.appendChild(fill);
  const meta = el("div", "coach-meta");
  meta.append(el("span", "", `步数 ${run.stepCount}/${run.maxSteps}`),
    el("span", "", run.stopReason || ""));
  card.progress.replaceChildren(goal, bar, meta);

  const steps = run.steps.filter((step) => !["QUESTION", "OBSERVATION"].includes(step.type));
  card.steps.replaceChildren(...steps.map(renderCoachStep));
  card.actions.replaceChildren();
  if (["RUNNING", "WAITING_ANSWER", "WAITING_REVIEW"].includes(status)) {
    card.actions.appendChild(coachButton("结束练习", "secondary",
      () => updateCoach(card, "/stop")));
  }
  if (status === "RUNNING" || status === "WAITING_REVIEW") {
    card.actions.appendChild(coachButton("继续练习", "primary", () => advanceCoach(card)));
  }
  if (["COMPLETED", "STOPPED", "FAILED"].includes(status)) {
    card.actions.appendChild(coachButton("再练一轮", "primary",
      () => updateCoach(card, null, null, true)));
  }
  card.actions.hidden = card.actions.childElementCount === 0;
  renderCoachPractice(card);
  setCoachBusy(card, card.updating);
}

function renderCoachPractice(card) {
  const { pendingQuestion, pendingAttempt } = card.run;
  const earlier = card.questionHistory.filter((question) => question.attempt
    && question.id !== pendingQuestion?.id);
  let history;
  if (earlier.length) {
    history = el("details", "coach-practice-history");
    history.appendChild(el("summary", "", `已答题目（${earlier.length}）`));
    for (const question of earlier.slice().reverse()) {
      history.appendChild(renderCoachQuestion(card, question, question.attempt));
    }
  }
  card.practice.replaceChildren();
  if (history) card.practice.appendChild(history);
  if (pendingQuestion) {
    card.practice.appendChild(renderCoachQuestion(card, pendingQuestion, pendingAttempt));
  } else if (card.run.status === "RUNNING") {
    card.practice.appendChild(el("p", "coach-empty", "教练正在准备练习，你也可以先提问。"));
  }
  setCoachBusy(card, card.updating);
}

function renderCoachQuestion(card, question, attempt) {
  const box = el("form", "question-card coach-question");
  const heading = el("h3");
  heading.append(iconEl("sparkles"), document.createTextNode(attempt ? "答题回顾" : "当前题目"));
  box.append(heading, el("div", "prompt", question.prompt));
  for (const option of question.options) {
    const row = el(attempt ? "div" : "label", "option");
    if (attempt) {
      row.classList.add("static");
      if (option.label === attempt.answer) row.classList.add("selected");
    } else {
      const radio = el("input");
      radio.type = "radio";
      radio.name = "answer";
      radio.value = option.label;
      radio.required = true;
      row.appendChild(radio);
    }
    row.appendChild(el("span", "", `${option.label}. ${option.body}`));
    box.appendChild(row);
  }

  if (attempt) {
    box.append(el("div", "question-answer", `你的答案：${attempt.answer}`),
      el("div", `question-result ${attempt.result}`,
        `判分：${coachResults[attempt.result] || attempt.result}${attempt.explanation ? "\n" + attempt.explanation : ""}`));
  } else {
    if (question.options.length === 0) {
      const open = question.type === "open";
      const input = el(open ? "textarea" : "input", "answer-input");
      if (open) input.rows = 4;
      input.name = "answer";
      input.required = true;
      input.maxLength = 4000;
      input.placeholder = open ? "写下你的思路，并说明理由" : "输入你的答案";
      input.setAttribute("aria-label", "练习答案");
      box.appendChild(input);
    }
    const submit = el("button", "primary", "提交答案");
    submit.type = "submit";
    const buttons = el("div", "coach-question-actions");
    buttons.appendChild(submit);
    if (card.run.stepCount < card.run.maxSteps) {
      const replace = coachButton("换一道题", "secondary", async () => {
        const feedback = card.textarea.value.trim();
        const applied = await updateCoach(card, `/questions/${question.id}/replace`, { feedback });
        if (applied && feedback) {
          if (card.textarea.value.trim() === feedback) card.textarea.value = "";
          appendCoachMessage(card, "user", feedback);
          appendCoachMessage(card, "assistant", "已按你的要求换题，原题已作废。");
          card.practice.scrollIntoView({ block: "nearest" });
        }
      });
      replace.title = "直接换题，或在聊天中告诉教练想怎么换";
      buttons.appendChild(replace);
    }
    box.appendChild(buttons);
    box.addEventListener("submit", async (event) => {
      event.preventDefault();
      const answer = new FormData(box).get("answer")?.trim();
      if (!answer || card.updating || card.sending) return;
      submit.textContent = "判分中…";
      await updateCoach(card, `/questions/${question.id}/attempts`, { answer });
      submit.textContent = "提交答案";
    });
  }
  renderMath(box);
  return box;
}

function advanceCoach(card) {
  return updateCoach(card, "/advance");
}

function setCoachBusy(card, busy) {
  card.updating = busy;
  for (const button of [...card.actions.querySelectorAll("button"), ...card.practice.querySelectorAll("button")]) {
    button.disabled = busy || card.sending;
  }
}

function applyCoachRun(card, run) {
  const previous = card.run;
  if (previous.sessionId !== run.sessionId) {
    clearCoachAttachments(card);
    card.questionHistory = [];
    card.messages.replaceChildren();
  } else if (previous.pendingQuestion && previous.pendingAttempt) {
    const question = { ...previous.pendingQuestion, attempt: previous.pendingAttempt };
    card.questionHistory = card.questionHistory.filter((item) => item.id !== question.id);
    card.questionHistory.push(question);
  }
  card.run = run;
  renderCoachRun(card);
}

async function updateCoach(card, path, body, restart = false) {
  if (card.updating || card.sending) return false;
  setCoachBusy(card, true);
  let applied = false;
  try {
    const previous = card.run;
    const run = restart ? await requestCoachRun(previous.pathId, previous.knowledgePointId)
      : await api(`/api/coach/runs/${previous.id}${path}`, {
        method: "POST",
        body: body ? JSON.stringify(body) : undefined
      });
    if (!card.element.isConnected) return false;
    applyCoachRun(card, run);
    if (!card.sending && document.activeElement !== card.textarea) {
      card.practice.scrollIntoView({ block: "nearest" });
    }
    if (path === "/advance" || path?.endsWith("/attempts")) refreshPath().catch(() => {});
    applied = true;
  } catch (error) {
    toast(error.message);
  } finally {
    setCoachBusy(card, false);
  }
  if (restart && applied && card.run.status === "RUNNING") advanceCoach(card);
  return applied;
}

function addCoachAttachments(card, files) {
  if (card.sending || !files.length) return;
  const combined = [...card.pendingFiles.map((entry) => entry.file), ...files];
  if (combined.length > 3) return toast("每条消息最多添加 3 个附件。");
  if (combined.some((file) => !file.size || !/\.(png|jpe?g|pdf|txt|md|markdown)$/i.test(file.name))) {
    return toast("请选择有效的 PNG、JPG、PDF、TXT 或 Markdown 附件。");
  }
  if (combined.reduce((size, file) => size + file.size, 0) > 10 * 1024 * 1024) {
    return toast("附件合计不能超过 10 MB。");
  }
  if (combined.some((file) => /\.(png|jpe?g)$/i.test(file.name) && file.size > 5 * 1024 * 1024)) {
    return toast("单张图片不能超过 5 MB。");
  }
  for (const file of files) {
    const image = /\.(png|jpe?g)$/i.test(file.name);
    card.pendingFiles.push({ file, image, url: image ? URL.createObjectURL(file) : "" });
  }
  renderCoachAttachments(card);
}

function clearCoachAttachments(card) {
  for (const entry of card.pendingFiles) if (entry.url) URL.revokeObjectURL(entry.url);
  card.pendingFiles = [];
  renderCoachAttachments(card);
}

function renderCoachAttachments(card) {
  card.selectedFiles.replaceChildren();
  card.selectedFiles.hidden = !card.pendingFiles.length;
  for (const entry of card.pendingFiles) {
    const chip = el("div", "coach-attachment");
    chip.appendChild(attachmentPreview(entry.file.name, entry.image, entry.url));
    const remove = iconButton("icon-btn", "x", `移除 ${entry.file.name}`);
    remove.disabled = card.sending;
    remove.onclick = () => {
      if (entry.url) URL.revokeObjectURL(entry.url);
      card.pendingFiles = card.pendingFiles.filter((file) => file !== entry);
      renderCoachAttachments(card);
      card.attach.focus();
    };
    chip.appendChild(remove);
    card.selectedFiles.appendChild(chip);
  }
}

function attachmentPreview(filename, image, url) {
  const preview = el("span", "attachment-preview");
  if (image) {
    const thumbnail = el("img");
    thumbnail.src = url;
    thumbnail.alt = "";
    preview.appendChild(thumbnail);
  } else {
    preview.appendChild(iconEl("file-text"));
  }
  const title = el("span", "", filename);
  title.title = filename;
  preview.appendChild(title);
  return preview;
}

function renderMessageAttachments(container, sessionId, files) {
  container.replaceChildren();
  for (const file of files) {
    const link = el("a", "coach-attachment");
    link.href = `/api/chat/sessions/${encodeURIComponent(sessionId)}/attachments/${encodeURIComponent(file.id)}`;
    link.target = "_blank";
    link.rel = "noopener noreferrer";
    link.appendChild(attachmentPreview(file.filename, file.contentType.startsWith("image/"), link.href));
    container.appendChild(link);
  }
}

function coachMessage(role, text, sessionId, attachments = []) {
  const message = el("div", `msg ${role}`, text);
  if (attachments.length) {
    const list = el("div", "coach-attachment-list");
    renderMessageAttachments(list, sessionId, attachments);
    message.appendChild(list);
  }
  return message;
}

function appendCoachMessage(card, role, text) {
  const message = coachMessage(role, text, card.run.sessionId);
  card.messages.appendChild(message);
  renderMath(message);
  message.scrollIntoView({ block: "nearest" });
  return message;
}

async function loadCoachHistory(card) {
  const endpoint = `/api/sessions/${card.run.sessionId}`;
  const [messages, questions] = await Promise.allSettled([
    api(endpoint + "/messages"), api(endpoint + "/questions")
  ]);
  if (!card.element.isConnected || endpoint !== `/api/sessions/${card.run.sessionId}`) return;
  if (messages.status === "fulfilled") {
    for (const message of messages.value.slice().reverse()) {
      const bubble = coachMessage(message.role, message.content, card.run.sessionId, message.attachments);
      card.messages.prepend(bubble);
      renderMath(bubble);
    }
  }
  if (questions.status === "fulfilled") {
    const recent = card.questionHistory;
    card.questionHistory = [...questions.value.filter((question) => !recent.some((item) => item.id === question.id)), ...recent];
    renderCoachPractice(card);
    if (!card.sending) card.timeline.scrollTop = card.timeline.scrollHeight;
  }
}

async function sendCoachMessage(card) {
  const text = card.textarea.value.trim();
  const files = card.pendingFiles;
  if ((!text && !files.length) || card.sending) return;
  const previous = card.run;
  card.sending = true;
  setCoachBusy(card, card.updating);
  card.send.disabled = true;
  card.attach.disabled = true;
  renderCoachAttachments(card);
  card.textarea.value = "";
  const user = appendCoachMessage(card, "user", text);
  const attachmentList = el("div", "coach-attachment-list");
  if (files.length) {
    user.appendChild(attachmentList);
    for (const entry of files) {
      const preview = el("span", "coach-attachment");
      preview.appendChild(attachmentPreview(entry.file.name, entry.image, entry.url));
      attachmentList.appendChild(preview);
    }
  }
  const assistant = appendCoachMessage(card, "assistant thinking", "思考中…");
  let attachmentsSaved = false;
  try {
    const questionId = previous.pendingQuestion?.id ?? "";
    const request = { method: "POST" };
    if (files.length) {
      const form = new FormData();
      form.append("message", text);
      form.append("questionId", questionId);
      for (const entry of files) form.append("files", entry.file);
      request.body = form;
    } else {
      request.headers = { "Content-Type": "application/json" };
      request.body = JSON.stringify({ message: text, questionId });
    }
    const response = await fetch(`/api/chat/sessions/${previous.sessionId}/turns`, request);
    if (!response.ok || !response.body) {
      const problem = await response.json().catch(() => null);
      const fallback = response.status === 413 ? "附件太大，请缩小后再试。" : "发送失败，请检查对话模型设置后重试。";
      throw new Error(problem?.message || fallback);
    }

    assistant.classList.remove("thinking");
    assistant.textContent = "";
    const reader = response.body.getReader();
    const decoder = new TextDecoder();
    let buffer = "";
    let completed = false;
    let replaced = false;
    try {
      while (true) {
        const { value, done } = await reader.read();
        if (done) break;
        buffer += decoder.decode(value, { stream: true });
        const frames = buffer.split(/\r?\n\r?\n/);
        buffer = frames.pop();
        for (const frame of frames) {
          const lines = frame.split(/\r?\n/);
          const event = lines.find((line) => line.startsWith("event:"))?.slice(6).trim();
          const data = lines.filter((line) => line.startsWith("data:"))
            .map((line) => line.slice(5).replace(/^ /, "")).join("\n");
          if (event === "token") assistant.textContent += data;
          if (event === "attachments") {
            renderMessageAttachments(attachmentList, previous.sessionId, JSON.parse(data));
            attachmentsSaved = true;
          }
          if (event === "coachRun") {
            const run = JSON.parse(data);
            if (run.id === card.run.id) {
              applyCoachRun(card, run);
              replaced = true;
            }
          }
          if (event === "error") throw new Error(data);
          if (event === "done") {
            assistant.textContent = data;
            completed = true;
          }
        }
        if (replaced) card.practice.scrollIntoView({ block: "nearest" });
        else assistant.scrollIntoView({ block: "nearest" });
      }
    } finally {
      reader.releaseLock();
    }
    if (!completed && !attachmentsSaved) throw new Error("这轮对话中断了，请重试。");
    clearCoachAttachments(card);
    renderMath(assistant);
  } catch (error) {
    if (attachmentsSaved) {
      clearCoachAttachments(card);
      renderMath(assistant);
      return;
    }
    // SSE 可能在后端换题已提交、前端收到 done 之前断开。
    if (!files.length && previous.id === card.run.id && previous.status === "WAITING_ANSWER") {
      const current = await api(`/api/coach/runs/${previous.id}`).catch(() => null);
      if (current && current.pendingQuestion?.id !== previous.pendingQuestion?.id) {
        applyCoachRun(card, current);
        assistant.classList.remove("thinking");
        assistant.textContent = "题目已更新，已同步当前练习。";
        card.practice.scrollIntoView({ block: "nearest" });
        return;
      }
    }
    user.remove();
    assistant.remove();
    if (!card.textarea.value) card.textarea.value = text;
    toast(error.message);
  } finally {
    card.sending = false;
    card.attach.disabled = false;
    renderCoachAttachments(card);
    setCoachBusy(card, card.updating);
    card.send.disabled = false;
  }
}
