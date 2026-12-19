(() => {
  const endpoint = "/api/model-settings";
  const dialog = $("model-settings");
  const content = $("model-settings-content");
  const loadStatus = $("model-settings-status");
  const providerForm = $("model-provider-form");
  const providerFields = $("model-provider-fields");
  const providerChoice = $("model-provider-choice");
  const providerName = $("model-provider-name");
  const baseUrl = $("model-provider-url");
  const apiKey = $("model-provider-key");
  const providerStatus = $("model-provider-status");
  const providerPreview = $("model-provider-preview");
  const providerModels = $("model-provider-models");
  const assignments = $("model-assignments");

  let settings;
  let draftModels = null;
  const directories = new Map();
  const roles = [
    { key: "chat", kind: "CHAT", title: "对话模型", usage: "用于聊天、大纲和学习教练。", prefix: "model-chat" },
    { key: "embedding", kind: "EMBEDDING", title: "Embedding 模型",
      usage: "用于新资料库。已有资料库继续使用各自索引的模型。", prefix: "model-embedding" }
  ];

  function status(node, message, error = false) {
    node.textContent = message;
    node.hidden = !message;
    node.dataset.error = error;
  }

  function post(path, payload) {
    return api(endpoint + path, { method: "POST", body: JSON.stringify(payload) });
  }

  function option(value, text) {
    const node = el("option", "", text);
    node.value = value;
    return node;
  }

  function providerOptions(select, placeholder, selected) {
    select.replaceChildren(option("", placeholder),
      ...settings.providers.map((provider) => option(provider.id, provider.name)));
    select.value = selected || "";
  }

  function editProvider(id) {
    providerOptions(providerChoice, "添加服务商", id);
    const provider = settings.providers.find((entry) => entry.id === id);
    providerName.value = provider?.name || "";
    baseUrl.value = provider?.baseUrl || "";
    apiKey.value = "";
    apiKey.placeholder = provider?.hasApiKey ? "已保存，留空保留现有 Key" : "无需认证时可留空";
    draftModels = null;
    renderProviderPreview(directories.get(id));
    status(providerStatus, "");
  }

  function renderProviderPreview(models = []) {
    providerModels.replaceChildren(...models.map((model) => el("li", "", model)));
    providerPreview.hidden = !models.length;
    providerPreview.open = false;
  }

  function directoryText(models) {
    return models.length ? `发现 ${models.length} 个模型。选择此服务商后可从列表挑选。`
      : "服务商返回了空列表，可以手动输入模型 ID。";
  }

  function label(text, input) {
    const wrapper = el("label", "", text);
    wrapper.appendChild(input);
    return wrapper;
  }

  function buildRole(role, providerId, modelId) {
    const form = el("form", "model-role");
    form.dataset.role = role.key;
    const fields = el("fieldset");
    fields.appendChild(el("legend", "", role.title));
    const current = el("p", "model-settings-note");
    fields.append(current, el("p", "model-settings-note", role.usage));

    const provider = el("select");
    provider.dataset.provider = "";
    provider.required = true;
    providerOptions(provider, "选择服务商", providerId);
    fields.appendChild(label("服务商", provider));

    const model = el("input");
    model.dataset.model = "";
    model.required = true;
    model.maxLength = 250;
    model.placeholder = "选择或手动输入模型 ID";
    model.spellcheck = false;
    model.value = modelId || "";
    const discovered = el("select");
    discovered.id = role.prefix + "-discovered";
    const discoveredLabel = label("已发现的模型", discovered);
    fields.append(discoveredLabel, label("模型 ID", model));

    function refreshDirectory() {
      const models = directories.get(provider.value) || [];
      discoveredLabel.hidden = models.length === 0;
      discovered.replaceChildren(option("", "从列表选择"),
        ...models.map((entry) => option(entry, entry)));
      if (models.includes(model.value)) discovered.value = model.value;
    }

    function showActive() {
      const selection = settings[role.key];
      const providerName = settings.providers.find((entry) => entry.id === selection?.providerId)?.name;
      current.textContent = selection
        ? `当前：${selection.model}${providerName ? " · " + providerName : " · 启动配置"}${selection.dimension ? " · " + selection.dimension + " 维" : ""}`
        : "当前未配置";
    }

    const buttons = el("div", "model-settings-actions");
    const test = el("button", "secondary", "测试");
    test.type = "button";
    const apply = el("button", "primary", "测试并应用");
    apply.type = "submit";
    buttons.append(test, apply);
    const result = el("p", "model-settings-status");
    result.setAttribute("role", "status");
    status(result, "");
    fields.append(buttons, result);
    form.appendChild(fields);

    provider.addEventListener("change", () => {
      model.value = "";
      refreshDirectory();
      status(result, "");
    });
    discovered.addEventListener("change", () => {
      if (discovered.value) model.value = discovered.value;
      status(result, "");
    });
    model.addEventListener("input", () => {
      discovered.value = model.value;
      status(result, "");
    });

    async function check(path) {
      if (!form.reportValidity() || !model.value.trim()) return;
      const input = { kind: role.kind, providerId: provider.value, model: model.value.trim() };
      fields.disabled = true;
      status(result, "正在测试模型…");
      try {
        const output = await post(path, input);
        const dimension = output.dimension ? `，向量维度 ${output.dimension}` : "";
        if (path === "/apply") {
          settings[role.key] = output;
          showActive();
          status(result, "已应用" + dimension + "。");
        } else {
          status(result, "测试通过" + dimension + "。");
        }
      } catch (error) {
        status(result, error.message, true);
      } finally {
        fields.disabled = false;
      }
    }

    test.addEventListener("click", () => check("/test"));
    form.addEventListener("submit", (event) => {
      event.preventDefault();
      check("/apply");
    });
    showActive();
    refreshDirectory();
    return form;
  }

  function renderRoles(suggestedProvider = "") {
    const forms = roles.map((role) => {
      const old = assignments.querySelector(`[data-role="${role.key}"]`);
      const selection = settings[role.key];
      const providerId = old?.querySelector("[data-provider]").value || selection?.providerId || suggestedProvider;
      const model = old && old.querySelector("[data-provider]").value === providerId
        ? old.querySelector("[data-model]").value
        : selection?.providerId === providerId ? selection.model : "";
      return buildRole(role, providerId, model);
    });
    assignments.replaceChildren(...forms);
  }

  $("model-settings-btn").addEventListener("click", async () => {
    dialog.showModal();
    $("model-settings-title").focus();
    status(loadStatus, "正在读取模型设置…");
    content.hidden = true;
    try {
      settings = await api(endpoint);
      assignments.replaceChildren();
      const providerId = settings.chat?.providerId || settings.embedding?.providerId || settings.providers[0]?.id;
      editProvider(providerId);
      renderRoles(providerId);
      content.hidden = false;
      status(loadStatus, "");
    } catch (error) {
      status(loadStatus, error.message, true);
    }
  });

  dialog.addEventListener("close", () => { apiKey.value = ""; });
  providerChoice.addEventListener("change", () => editProvider(providerChoice.value));
  [baseUrl, apiKey].forEach((input) => input.addEventListener("input", () => {
    draftModels = null;
    renderProviderPreview();
    status(providerStatus, "");
  }));

  $("model-provider-discover").addEventListener("click", async () => {
    if (!baseUrl.reportValidity()) return;
    const id = providerChoice.value;
    const connection = { providerId: id || null, baseUrl: baseUrl.value.trim(),
      apiKey: apiKey.value.trim() || null };
    providerFields.disabled = true;
    status(providerStatus, "正在获取模型列表…");
    try {
      draftModels = await post("/discover", connection);
      renderProviderPreview(draftModels);
      const saved = settings.providers.find((provider) => provider.id === id);
      if (saved && saved.baseUrl === connection.baseUrl.replace(/\/+$/, "") && !connection.apiKey) {
        directories.set(id, draftModels);
        renderRoles(id);
        status(providerStatus, directoryText(draftModels));
      } else {
        status(providerStatus, draftModels.length
          ? `发现 ${draftModels.length} 个模型，保存服务商后即可选择。`
          : directoryText(draftModels));
      }
    } catch (error) {
      status(providerStatus, error.message, true);
    } finally {
      providerFields.disabled = false;
    }
  });

  providerForm.addEventListener("submit", async (event) => {
    event.preventDefault();
    const input = { id: providerChoice.value || null, name: providerName.value.trim(),
      baseUrl: baseUrl.value.trim(), apiKey: apiKey.value.trim() || null };
    providerFields.disabled = true;
    status(providerStatus, "正在保存服务商…");
    try {
      const provider = await post("/providers", input);
      settings.providers = settings.providers.filter((entry) => entry.id !== provider.id);
      settings.providers.push(provider);
      const models = draftModels;
      directories.delete(provider.id);
      if (models) directories.set(provider.id, models);
      editProvider(provider.id);
      renderRoles(provider.id);
      status(providerStatus, models ? directoryText(models) : "服务商已保存，可以获取模型列表或手动输入模型 ID。");
    } catch (error) {
      status(providerStatus, error.message, true);
    } finally {
      providerFields.disabled = false;
    }
  });
})();
