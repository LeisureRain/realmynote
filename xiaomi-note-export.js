/**
 * 小米笔记导出 →「我的记事本」App 导入文件（JSON）
 *
 * 用法：
 *   1. 浏览器登录 https://i.mi.com 并进入「笔记」页面
 *   2. 按 F12 打开开发者工具 → Console（控制台）
 *   3. 整段粘贴本脚本，回车执行
 *   4. 等待进度跑完，浏览器会自动下载 xiaomi-notes-*.json
 *   5. 把该文件传到手机，在「我的记事本」App 里：⋮ → 导入笔记 → 选择它
 *
 * 说明：
 *   - 翻页依据接口返回的 syncTag / lastPage，ts 用当前时间即可（无需手填 initTs）
 *   - 列表接口的 snippet 是摘要（长笔记会被截断），脚本默认逐条调详情接口取完整正文；
 *     某条详情请求失败时自动回退用摘要，不会中断整体导出
 *   - 产出格式与 App 的 JSON 备份格式一致：
 *     { "app":"realmynote", "version":1, "notes":[{ "createdAt":"yyyy-MM-dd HH:mm:ss", "content":"..." }] }
 */

// ====================== 配置项 ======================
const CONFIG = {
  baseUrl: "https://i.mi.com/note/full/page",          // 笔记列表（分页）
  detailUrl: (id) => `https://i.mi.com/note/note/${id}/`, // 单条笔记详情
  limit: 200,             // 每页条数
  fetchFullContent: true, // true=逐条拉取完整正文（推荐）；false=只用列表摘要（快，但长笔记会截断）
  detailDelayMs: 250,     // 详情请求间隔毫秒，太快可能触发风控
  pageDelayMs: 500        // 翻页请求间隔毫秒
};

// ====================== 工具函数 ======================
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

/** HTML 实体解码（&nbsp; &amp; 等） */
const decodeEntities = (s) => {
  const ta = document.createElement("textarea");
  ta.innerHTML = s;
  return ta.value;
};

/**
 * 清洗小米笔记正文：
 * 去掉 <text>/<input>(待办勾选)/<img>/<sound> 等标记，段落转换行，解码实体
 */
const cleanContent = (raw = "") => {
  if (!raw) return "";
  let t = String(raw)
    .replace(/<img[^>]*\/?>/gi, "")     // 图片占位（纯文本 App 不保留图片）
    .replace(/<sound[^>]*\/?>/gi, "")   // 录音占位
    .replace(/<input[^>]*\/?>/gi, "")   // 待办复选框
    .replace(/<\/text\s*>/gi, "\n")     // 段落结束 → 换行
    .replace(/<[^>]+>/g, "");           // 其余所有标签
  t = decodeEntities(t);
  return t.replace(/\r/g, "").replace(/\n{3,}/g, "\n\n").trim();
};

/** 毫秒时间戳 → "yyyy-MM-dd HH:mm:ss"（与 App 导入格式完全匹配） */
const fmtDateTime = (ms) => {
  const d = new Date(Number(ms));
  if (isNaN(d.getTime())) return "";
  const p = (n) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ` +
         `${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`;
};

/** 通用请求：带 Cookie，校验业务码 */
const apiGet = async (url) => {
  const res = await fetch(url, { credentials: "include" });
  if (!res.ok) throw new Error(`HTTP ${res.status}`);
  const json = await res.json();
  if (json.code !== 0) throw new Error(`接口返回异常：${JSON.stringify(json).slice(0, 200)}`);
  return json;
};

/** 拉取一页笔记列表 */
const requestPage = async (syncTag) => {
  const params = new URLSearchParams({ limit: CONFIG.limit, ts: Date.now() });
  if (syncTag) params.append("syncTag", syncTag);
  return apiGet(`${CONFIG.baseUrl}?${params}`);
};

/** 拉取单条笔记完整正文 */
const fetchDetail = async (id) => {
  const json = await apiGet(`${CONFIG.detailUrl(id)}?ts=${Date.now()}`);
  return json.data?.entry?.content ?? "";
};

/** 触发浏览器下载 */
const downloadJson = (obj, fileName) => {
  const blob = new Blob([JSON.stringify(obj, null, 2)], { type: "application/json" });
  const a = document.createElement("a");
  a.href = URL.createObjectURL(blob);
  a.download = fileName;
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(a.href);
};

// ====================== 主逻辑 ======================
const exportXiaomiNotes = async () => {
  // 1. 分页拉取全部列表条目
  const entries = [];
  let syncTag = null;
  let page = 0;
  while (true) {
    page++;
    console.log(`📄 正在拉取第 ${page} 页……`);
    const res = await requestPage(syncTag);
    const data = res.data ?? {};
    const pageEntries = data.entries ?? [];
    // 过滤掉文件夹等非笔记条目
    entries.push(...pageEntries.filter((e) => e.type !== "folder"));
    console.log(`   本页 ${pageEntries.length} 条，累计 ${entries.length} 条`);
    if (data.lastPage || pageEntries.length === 0) break;
    syncTag = data.syncTag;
    await sleep(CONFIG.pageDelayMs);
  }
  console.log(`✅ 列表拉取完成，共 ${entries.length} 条笔记`);

  // 2. 逐条获取完整正文（可配置关闭）
  const notes = [];
  let detailFailed = 0;
  for (let i = 0; i < entries.length; i++) {
    const e = entries[i];
    let content = "";
    if (CONFIG.fetchFullContent && e.id != null) {
      try {
        content = await fetchDetail(e.id);
        await sleep(CONFIG.detailDelayMs);
      } catch (err) {
        detailFailed++;
        console.warn(`   ⚠️ 第 ${i + 1} 条详情获取失败（${err.message}），回退用摘要`);
      }
    }
    if (!content) content = e.snippet ?? "";
    content = cleanContent(content);
    if (!content) continue; // 空内容（如纯图片笔记）跳过

    notes.push({
      createdAt: fmtDateTime(e.createDate),
      content: content
    });
    if ((i + 1) % 20 === 0 || i === entries.length - 1) {
      console.log(`   📝 已处理 ${i + 1}/${entries.length}`);
    }
  }

  // 3. 按 App 备份格式组装并下载
  const result = {
    app: "realmynote",
    version: 1,
    exportedAt: fmtDateTime(Date.now()),
    source: "xiaomi-cloud-note",
    notes: notes
  };
  const stamp = fmtDateTime(Date.now()).slice(0, 10).replace(/-/g, "");
  downloadJson(result, `xiaomi-notes-${stamp}.json`);

  console.log("🎉 导出完成！");
  console.log(`   有效笔记 ${notes.length} 条（跳过空内容 ${entries.length - notes.length} 条，详情失败回退 ${detailFailed} 条）`);
  console.log("   文件已下载，传到手机后在「我的记事本」里：⋮ → 导入笔记 → 选择该 JSON 文件");
  return result;
};

await exportXiaomiNotes();
