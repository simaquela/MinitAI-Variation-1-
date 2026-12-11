# MinitAI 提交视频：流程、讲稿、画面（G12_T5_MinitAI）

> 目标时长 **6:50**（硬上限 7:00，留 10 秒余量）。16:9，1920×1080。
> 讲稿全英文，由组员自己录。**纯文字讲稿以 `pitch-video/SCRIPT.txt` 为准**（本文件里的英文句子是旧版，措辞有几处已经在 SCRIPT.txt 里改过）。幻灯片：`pitch-video/slides.html`（浏览器打开，→ / 空格 / 点击翻页，F 全屏，G 显示讲者圆圈位置，第 13 页按 E 给快剪的异常打勾）。旧版留在 `slides-v1-old.html`。
> 风格：墨青纸本（暖白纸底 + 墨蓝字，app 的 teal 只用于线条和强调，amber 做高亮；标题、Demo、成果、致谢四页用墨蓝底）。标题用 Fraunces 衬线体，正文用 app 的 Plus Jakarta Sans，代码用等宽字体。每页内容垂直居中，配真实截图、局部放大图或真实代码。仍遵守 taste-skill：没有小标签、emoji、编造数字、数字条，只有标题页有一次入场动画。上一版保存在 `slides-v2-teal.html`。
> 字体从 Google Fonts 加载，录制时电脑要联网；断网会退回 Georgia。
> 末尾宣传片：用 `/video-shotcraft` 另做 16:9 版本（见第 9 段）。

## 0. 官方要求 → 对应时段（逐项打勾）

| 官方要求（5–7 分钟视频） | 在哪一段满足 |
|---|---|
| Introduction | ① ② |
| UN SDG 命名并解释 | ② |
| Code walkthrough（类、继承、数组、AIHelper、Scanner 菜单） | ⑤ |
| Live demo（GUI 必须用 Java 后端） | ④ |
| 生成的 .txt 文件 + 重启后重新加载 + 报告存档 | ⑥ |
| 每一个自定义异常都要展示（22 个） | ⑦（5 个现场 + 17 个快剪） |
| AI 不可用时的 fallback（AIServiceException） | ⑦ 第 1 个现场异常 |
| 四位组员都出镜讲解 | ② Jin Xian / ④ Joy-Elle / ⑤⑥ Chee Kin / ⑦ Amir / ⑧ 全员 |

> 组员分工是我按段落难度暂定的，**不是根据谁写了哪部分代码**。请按实际贡献调换：谁写的模块，谁讲那一段，评审追问时最稳。

## 1. 时间轴总览

```
0:00 ──0:15──────0:55──1:20────────────3:05────────────4:25────5:05──────────6:05──6:20────────6:50
 │ ①开场 │ ②问题+SDG │③方案│    ④ 现场 Demo     │   ⑤ 代码讲解    │⑥文件重启│  ⑦ 22个异常  │⑧收尾│ ⑨宣传片 │
 │ 15s  │   40s    │ 25s │      105s         │     80s        │  40s   │     60s     │ 15s │  30s   │
```

| # | 时段 | 长度 | 主讲 | 画面类型 | 幻灯片 |
|---|---|---|---|---|---|
| ① | 0:00–0:15 | 15s | 无旁白 / 全员 | 宣传片开头 5s + 标题卡 | S1 |
| ② | 0:15–0:55 | 40s | Ho Jin Xian | 真人出镜（画中画）+ 幻灯片 | S2 S3 S4 |
| ③ | 0:55–1:20 | 25s | Ho Jin Xian | 幻灯片 | S5 S6 |
| ④ | 1:20–3:05 | 105s | Joy-Elle Abigail Andy | 屏幕录制（浏览器 + Chrome 插件） | S7 过场 |
| ⑤ | 3:05–4:25 | 80s | Chew Chee Kin | 幻灯片 + IDE 录屏 + 控制台 | S8–S11 |
| ⑥ | 4:25–5:05 | 40s | Chew Chee Kin | 文件管理器 / 记事本 + 重启录屏 | S12 |
| ⑦ | 5:05–6:05 | 60s | Amir Hazriq | 屏幕录制 + 快剪 + 幻灯片 | S13 |
| ⑧ | 6:05–6:20 | 15s | 全员 | 幻灯片 + 全员画面 | S14 S15 |
| ⑨ | 6:20–6:50 | 30s | 无旁白 | 16:9 宣传片 | — |

**画面约定**：真人讲话时，主画面是幻灯片，讲话人头像放圆形画中画（约 250px），位置在每页留空的角落（按 G 看到虚线圆）。录屏段落主讲人只出声，段落开头 2 秒露脸介绍自己。所有录屏统一 1920×1080、浏览器缩放 125%，鼠标开启高亮。

---

## 2. 分段讲稿与画面

### ① 开场 Hook（0:00–0:15，15s）

| 时间 | 画面 | 声音 |
|---|---|---|
| 0:00–0:05 | 宣传片开头的"老板开会讲两小时"那一段（从 `minitai-promo` 的 16:9 版本截取） | 宣传片原声 |
| 0:05–0:15 | **S1 标题页**（墨蓝底）：MinitAI 图标、"AI meeting minutes for Malaysian teams"、真实 dashboard 截图 | 轻音乐，无旁白 |

### ② 问题 + SDG + 团队（0:15–0:55，40s）— Ho Jin Xian

**画面**：S2（真实的 Manglish 会议句子，标出部门和截止时间）→ S3（SDG 8.2）→ S4（四人分工表）。Jin Xian 画中画。

> **Script (Jin Xian):**
> Hi, I'm Jin Xian from Group 12, and this is MinitAI.
> *(S2)* Here's a line from our sample meeting: "Eh boss, next week punya client pitch tu, marketing kena settle slides by Friday lah, finance check budget sekali, engineering fix login bug asap." That one sentence gives work to three departments. When nobody writes formal minutes, those decisions leave the room with no owner and no due date.
> *(S3)* That lost time is a real productivity problem for Malaysian SMEs. MinitAI supports **SDG 8, Decent Work and Economic Growth — target 8.2**: higher productivity through technology and innovation. We turn meetings into minutes and owned, dated tasks, and we keep workloads fair: no department can hold more than five open tasks.
> *(S4)* Our team: I'll introduce the idea, Joy-Elle runs the live demo, Chee Kin walks through the Java code, and Amir shows how we handle errors.

### ③ 方案与架构（0:55–1:20，25s）— Ho Jin Xian

**画面**：S5（7 步流程图逐步亮起）→ S6（架构图）。

> **Script (Jin Xian):**
> *(S5)* Here's the flow. Capture a meeting — live mic, the Chrome extension reading Teams or Meet captions, or a pasted transcript. ILMU AI writes formal minutes and splits the work by department. A human reviews the draft before anything is saved. Then owners hand in their work, AI checks it, and a supervisor approves.
> *(S6)* Everything runs on a Java backend. The web app and the extension only display data and call our Java REST API — all the rules, the AI calls and the text-file storage live in Java.

### ④ 现场 Demo（1:20–3:05，105s）— Joy-Elle Abigail Andy

**开拍前准备**：服务器运行中（`start-minitai.bat`），`config.txt` 有有效 ILMU key；Chrome 已登录 `admin`；准备一段约 30 秒的 Manglish 会议稿（例如 Marketing 要做新年促销海报、Finance 周五前确认预算、Engineering 修登录 bug）；第二个浏览器 profile 登录 `staff`，第三个登录 `lead`。先清理同名会议，避免意外触发 DuplicateMeetingException。

| 时间 | 画面（录屏） | Script (Joy-Elle) |
|---|---|---|
| 1:20–1:25 | S7 过场卡 "Live demo"，Joy-Elle 露脸 | "Hi, I'm Joy-Elle. Let's run a real meeting through MinitAI." |
| 1:25–1:50 | `transcribe.html`：选语言 → Start Live Transcription → 对麦克风讲 Manglish，字幕实时出现 | "I'm logged in as the manager. I press record and just talk — in Manglish. ILMU's speech recognition streams the transcript live, and our Java normaliser fixes casing, names and chunk overlaps." |
| 1:50–2:15 | 点 Analyze → `review.html`：AI 纪要、按部门分好的任务、负责人下拉、截止日期 → 改一个负责人 → Save | "One click, and ILMU AI drafts formal minutes and tasks for each department, with a suggested owner and due date. Nothing is saved until a person reviews it — I'll change this owner, then save." |
| 2:15–2:30 | `board.html` 部门看板 → 任务卡 View details（负责人、截止、活动记录） | "The tasks land on the department board with real due dates. Overdue and due-soon tags are calculated in Java." |
| 2:30–2:50 | 切到 `staff` 浏览器：My tasks → 提交作业 → AI 评分出现 → 切到 `lead`：`work.html` → Approve → 任务变 COMPLETED | "Now as an employee: I hand in my work inside the task. ILMU AI scores it against the department's criteria. My supervisor sees the score and approves — and the task is done." |
| 2:50–3:00 | Google Meet 测试会议开字幕 → 侧边栏插件 Sync live captions → 字幕行落入面板 | "For online meetings, our Chrome extension reads Meet or Teams captions directly — no bot joins the call." |
| 3:00–3:05 | Dashboard 右下角 Lambtae：问 "Which tasks have no owner?" → 回答 + 按钮 | "And Lambtae, our assistant, answers from your own data only." |

> 如果 105 秒超时：先砍插件段（2:50–3:00），在第 ⑧ 段宣传片里插件画面仍会出现。

### ⑤ 代码讲解（3:05–4:25，80s）— Chew Chee Kin

**画面**：S8–S11 幻灯片为主，每张切 3–5 秒 NetBeans/VS Code 真实文件（放大到 150%，高亮对应行），最后切到控制台菜单。

| 时间 | 画面 | Script (Chee Kin) |
|---|---|---|
| 3:05–3:25 | **S8** Task / UrgentTask 真实代码；切 IDE：`model/Task.java:11` `public abstract class Task`、`calculatePriorityScore()` 抽象方法 → `UrgentTask` 覆写 | "I'm Chee Kin, and here's the Java behind it — 92 classes. Task is abstract, and UrgentTask, ClientDeliverable and RoutineTask each override the priority score and the deadline warning. User, Workspace, Message, CompanyRole and Review follow the same pattern — that's how one menu behaves differently for a manager, a supervisor, an employee and a guest." |
| 3:25–3:45 | **S9** 数组代码；切 IDE：`model/Department.java` `Task[] tasks` + `int taskCount` + `CAPACITY = 5` | "We store objects in plain arrays with a separate counter — no ArrayList, no HashMap. Adding, searching and deleting are loops. The capacity rule lives right here: a sixth open task throws DepartmentCapacityExceededException." |
| 3:45–4:10 | **S10** AIHelper；切 IDE：`service/AIHelper.java:78` `public String ask(String prompt)`、`HttpURLConnection`、`indexOf/substring` 解析、`ai_log.txt` | "Every AI request goes through one class, AIHelper, and its ask method. It uses java.net.HttpURLConnection, builds and parses JSON with indexOf and substring — no libraries. The API key is read from config.txt, which is never committed. Every AI reply shown to a user is appended to ai_log.txt." |
| 4:10–4:25 | **S11**；切控制台：启动后出现 Login/Register/Guest 菜单 → 登录 admin → 26 项菜单滚过 | "Besides the GUI, there's a full Scanner text menu — 26 options, filtered by role, and every input is validated." |

### ⑥ 文件存储 + 重启重载（4:25–5:05，40s）— Chew Chee Kin

| 时间 | 画面 | Script (Chee Kin) |
|---|---|---|
| 4:25–4:40 | **S12** tasks.txt 真实行 → 切文件管理器：`minitai/` 下 `tasks.txt`、`meetings.txt`、`users.txt`；记事本打开 `tasks.txt`，高亮刚才 demo 保存的那一行 | "All data is plain text. Here's the task we just saved in the demo — one line, pipe-separated, with its due date and owner. The format of every file is documented in our README." |
| 4:40–4:55 | 关掉服务器窗口 → 重新运行 `start-minitai.bat` → 刷新看板，任务仍在 | "Now I stop the server completely… and start it again. Everything reloads from the text files — same meeting, same tasks, same owner." |
| 4:55–5:05 | 控制台选项 6 导出报告 → 打开 `reports/` 下生成的 `.txt` | "Reports are saved to files too, in the reports folder." |

### ⑦ 22 个自定义异常（5:05–6:05，60s）— Amir Hazriq

**结构**：5 个现场演示（每个约 7 秒）+ 17 个快剪（每个约 1.3 秒，画面只停在红色错误提示 / `[ExceptionName] message`，配字幕标出异常名）+ S13 收束。

**现场 5 个（1 句话 + 1 个动作）：**

| 时间 | 异常 | 触发方式（画面） | Script (Amir) |
|---|---|---|---|
| 5:05–5:08 | — | S13 22 个异常名（现场演示的 5 个是 teal 色），Amir 露脸 | "I'm Amir. MinitAI has 22 custom exceptions, and invalid input never crashes it." |
| 5:08–5:17 | AIServiceException | 关掉 Wi-Fi（或临时清空 `config.txt` 的 key 后重启）→ Analyze → 出现 fallback 提示 + 离线解析结果 | "If the AI key or the internet is gone, AIHelper throws AIServiceException, we show a clear message, and the offline parser still produces a draft." |
| 5:17–5:24 | DepartmentCapacityExceededException | 某部门已有 5 个待办 → 审核页再保存第 6 个 | "A sixth open task in one department is refused." |
| 5:24–5:31 | DuplicateMeetingException | 用 demo 里已保存的会议标题再保存一次 | "Meeting titles must be unique." |
| 5:31–5:38 | UnauthorizedActionException | `staff` 账号尝试删除任务（或访客点编辑）→ 403 红字 | "An employee can't delete tasks — that's role-based permission in Java." |
| 5:38–5:43 | InvalidCredentialsException | 登录页输错密码 | "And a wrong password is handled, not crashed." |

**快剪 17 个（5:43–6:02，约 19 秒，无旁白，只配字幕 + 轻节奏音效）：**

| # | 异常 | 推荐触发方式（控制台最快） |
|---|---|---|
| 1 | InvalidRegistrationException | 注册：密码少于 6 位 |
| 2 | InvalidTranscriptException | 控制台 8：输入不足 15 字的会议稿 |
| 3 | InvalidMeetingException | 审核页日期填 `2026-02-30` |
| 4 | MeetingNotFoundException | 控制台 6：输入 `M-99` |
| 5 | TaskNotFoundException | 控制台 5：输入 `T-999` |
| 6 | InvalidAudioException | `curl -X POST "http://localhost:8090/api/asr/transcribe?language=en"`（空 body） |
| 7 | InvalidQuestionException | 控制台 11：直接按 Enter（空问题） |
| 8 | InvalidDepartmentNameException | 重命名部门为空 / 与已有部门同名 |
| 9 | DepartmentNotFoundException | 把任务移到不存在的部门 key |
| 10 | TeamNotFoundException | 控制台 12：加入公司输入错误邀请码 `ZZZZZZ` |
| 11 | InvalidTeamException | 已是成员却再次加入同一公司 |
| 12 | NoCompanyException | 控制台：离开唯一的公司 |
| 13 | InvalidMessageException | 控制台 13：#general 发空消息 |
| 14 | InvalidActionException | Lambtae 提议"标记完成"后，先在别处完成该任务，再点按钮（409） |
| 15 | InvalidSubmissionException | 控制台 25：提交空作业 |
| 16 | SubmissionNotFoundException | 控制台 26：输入 `S-999` |
| 17 | WorkspaceSaveException | `attrib +r tasks.txt` 设为只读后保存任务（演示完 `attrib -r` 还原） |

| 时间 | 画面 | Script (Amir) |
|---|---|---|
| 6:02–6:05 | 回到 S13，按 E，快剪的 17 个变绿 | "Twenty-two exceptions — all thrown, all caught." |

> ⚠️ 触发方式来自报告里的异常表和代码，**我没有逐个实测**。录制前请按这张表完整彩排一遍；任何一个触发不出来，告诉我，我去查代码给出准确步骤。第 12、14、17 个最可能需要调整。

### ⑧ 收尾（6:05–6:20，15s）— 全员

**画面**：S14 三句事实（数字写在句子里，不做数字条）→ S15 Thank you。

| 时间 | 讲话人 | Script |
|---|---|---|
| 6:05–6:11 | Jin Xian | "Four languages, three roles, one Java backend — and on our 50,000-case benchmark, our pipeline cut speech-to-text errors from 5.56% to 0.38%." |
| 6:11–6:16 | Joy-Elle | "MinitAI writes the minutes, so the team can start on the tasks." |
| 6:16–6:20 | 全员合声 | "This is MinitAI. Thank you!" |

> 0.38% 是**合成数据回归基准**的结果（`AsrAccuracyBenchmark`，50,000 例），不是真实会议录音的准确率。讲稿里已写成 "on our 50,000-case benchmark"，不要改成 "99.6% accurate"，评审追问时站不住。

### ⑨ 宣传片收尾（6:20–6:50，30s）

现有 `minitai-promo/out/minitai-en.mp4` 是 **9:16 竖屏、约 90 秒**，直接放进 16:9 视频两边会是大黑边，且太长。建议用 `/video-shotcraft` 在同一个 Remotion 项目里做 **16:9、30 秒剪辑版**（复用现有镜头：会议痛点 → 录音 → 纪要 → 任务 → 审批 → 插件 → Logo）。第 ① 段开头的 5 秒也从这个版本里截。

---

## 3. 录制与剪辑清单

- [ ] 每人单独录旁白（手机靠近嘴、安静房间），剪辑时对齐画面，比边录屏边讲更容易控制时长。
- [ ] 每段录完用秒表计时，超过表中时长 10% 就删句子，不要加速。
- [ ] 录屏前：关通知、隐藏书签栏、`config.txt` 不要出现在画面里（API key 不能入镜）。
- [ ] 异常 17 项彩排一遍，确认每个都能显示异常名。
- [ ] 重启演示要真的关掉服务器窗口，让评审看到进程结束。
- [ ] 导出 1080p MP4，文件名 `G12_T5_MinitAI.mp4`，总长 6:40–7:00 之间。
