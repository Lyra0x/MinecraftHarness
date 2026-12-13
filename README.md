# MinecraftHarness

**Real-time AI Minecraft (26.3) building, VFX/SFX, and playable command-block / datapack minigame harness powered by OpenClaw—or standalone as a single drop-in JAR.**  
Type one line in chat (`!<prompt>`) and watch AI design original builds, interiors, and playable minigames right where you are looking—with **no client mods required** (vanilla Java 26.3 + optional Iris/shaders).

> **[日本語クイックスタート (Japanese Quick Start)](#日本語クイックスタート)** は下部にあります。

---

## Highlights
- **Hybrid Architecture — Single-JAR Standalone + OpenClaw Gateway Mode**:
  - **Drop-in Single-JAR Mode**: Just drop `MinecraftHarness-*.jar` into your PaperMC / Purpur 26.3 `plugins/` folder and run `/mh key <provider> <API_KEY>`—the built-in Java 25 agent runs with **zero Node.js or external processes required**.
  - **OpenClaw Gateway + Live Dashboard Mode**: When the Node.js Bridge is connected (`.\restart-all.ps1`), the plugin automatically delegates to **OpenClaw** (`:18789`) over HTTP + in-memory Streamable HTTP MCP (or `.\restart-all.ps1 -Direct`). Works with Cerebras, OpenCode Go, OpenRouter, OpenDesign Go, Command Code, or any OpenAI-compatible provider.
- **Streaming Speculative Execution & Activity-Aware Timeouts**:
  - Incrementally parses streamed tool-call JSON as tokens arrive and starts placing blocks in PaperMC **while the model is still generating** (in both Bridge and standalone JAR modes).
  - Activity-based idle timeout resets on every streamed reasoning/output/tool chunk, so long multi-step reasoning builds are never cut off mid-stream.
- **Player Gaze Anchor & Persistent `anchorId`**: Captures raycast `lookTarget`, nearest-cardinal `(right, up, forward)` local coordinate basis, terrain heightmap, and `recentStructures` (`s1`, `s2`, ...) so follow-up edits target the exact build even after you walk around.
- **Expressive Geometry & Space Tools (No Canned Templates)**:
  - Full geometric primitive suite (`box`, `hollow_box`, `pillar`, `cylinder`, `dome`, `arch`, `stairs_run`, `bridge`, `spiral`, `ring`, `scatter`, `pattern`, `blocks`, `clear`)
  - Universal **`mirrorX`** (auto-flips directional facing & double-door hinges) and **`repeat`** modifiers on any op
  - **3D Region `move` / `shift` / `copy`** (plus `/mh shift <du>` / `/mh shift <dr> <du> <df>`) with 2-phase snapshot-first shifting so overlapping moves (e.g. lowering a build by 3 blocks) never corrupt blocks and remain fully undoable
  - **Physical Auto-Fixers**: Auto-completes upper door halves & double-door hinges, bed heads, 2-block tall flora, stair headroom clearance (`autoHeadroom`), and common block-state aliases
- **Playable Command Blocks & Datapacks**:
  - Automatic Impulse/Repeating/Chain command block wiring (`auto:1b`, `{{REL r u f}}` coordinate macros, glass Command Core, arena triggers) and persistent `mc_function_pack` datapacks (26.3 `pack_format` 121)
  - 1ms live Mojang **Brigadier** syntax validation
- **Cinematic VFX / SFX, Live HUD & Recording Tools**:
  - Hovering constructor drones firing particle lasers, FPS-capped `BlockDisplay` pop-in animations, pentatonic amethyst chimes, persistent `illumination` particle presets
  - Live BossBar telemetry showing phase, TTFT, tok/s, **live output token count**, cache hit %, and reasoning breakdown—plus per-step in-game chat replies (even during multi-step tool loops) and accurate runtime badges (`[OpenClaw]` / `[Direct AI]` / `[AI]`)
  - `/mh film on` clean recording HUD & `/mh cam orbit|dolly` camera rigs
- **Live Telemetry & Vision Dashboard (`http://127.0.0.1:25581/`)**:
  - Real-time streaming reasoning viewer, TTFT / queue / prompt / completion timing, Server TPS & E2E TPS, Prompt Cache Hit %, live-synced model/thinking dropdowns, and captured `mc_take_photo` screenshots

---

## Project Layout
- `plugin/` — PaperMC 26.3 Java plugin (`MinecraftHarness-*.jar`, local WebSocket `:25580`)
- `bridge/` — Node.js TypeScript Bridge daemon (`:25581`), Telemetry Proxy (`:25582`), Direct Agent, MCP server (`mc_*`), and prompt workspace
- `config/` — Clean configuration template (`openclaw.example.json`)
- `server/` — PaperMC 26.3 local server setup & launch scripts

---

## Quick Start (Windows — 3 Steps)

### Prerequisites
- **Java 25+**
- **Node.js 20+** (for the Bridge)
- **Minecraft Java Edition 26.3** (tested on PaperMC 26.3 build 273 with Java 25 — plugin load, Brigadier validation, world-coordinate building, datapack format detection, and undo were verified)
- An API key for Cerebras, OpenCode Go, OpenRouter, OpenDesign Go, Command Code, or any OpenAI Chat Completions-compatible model with tool calling

> **Standalone Single-JAR Mode (No Node.js Required)**: You can download `MinecraftHarness-*.jar` directly from [GitHub Releases](https://github.com/ykundesu/MinecraftHarness/releases), drop it into your PaperMC / Purpur `plugins/` folder, start the server, and run `/mh key <cerebras|opencode-go|openrouter|opendesign|commandcode> <YOUR_API_KEY>` (or edit `plugins/MinecraftHarness/config.yml`). When no external Bridge is connected, the plugin's built-in Java AI agent handles prompts automatically! If you also run the Node.js Bridge (`.\restart-all.ps1`), the plugin automatically switches to OpenClaw Gateway + Live Telemetry Dashboard mode.
>
> **Standalone retry & token budget**: if the model ends a build request with text only before any tool call, or its response is cut off by the output token limit (`finish_reason=length`), MinecraftHarness does not show that text as the result; it adds a correction and retries up to 3 times. `standalone.maxCompletionTokens` (default `65536`) sets the per-call output budget, and if a provider rejects it the plugin halves it automatically. `finish_reason` is logged and shown in the HUD.

### 1. Configure your API key
Copy `.env.example` to `.env` in the project root and set your key:
```powershell
Copy-Item .env.example .env
# Edit .env and set CEREBRAS_API_KEY=... (or another provider's API key)
```

### 2. Build & launch PaperMC + Bridge in one command
```powershell
.\restart-all.ps1
```
This automatically:
- Bootstraps `.openclaw-home/.openclaw/openclaw.json` from `config/openclaw.example.json`
- Downloads PaperMC 26.3 (first run only; see EULA notice below)
- Builds the Java plugin (`plugin/`) and installs/builds the TypeScript Bridge (`bridge/`)
- Launches **PaperMC (:25565)**, **OpenClaw Gateway (:18789)**, and **Bridge + Telemetry Dashboard (`http://127.0.0.1:25581/`)** in parallel *(automatically falls back to standalone Direct Mode if OpenClaw is not installed locally)*

*(Options: `.\restart-all.ps1 -Build` to force rebuild, `.\restart-all.ps1 -StopOnly` to stop cleanly, `.\restart-all.ps1 -Direct` to run standalone without OpenClaw Gateway.)*

### 3. Join & build
1. Connect in Minecraft Java 26.3 to `localhost:25565`.
2. Make yourself OP in the PaperMC server console (`op <your_minecraft_name>`).
3. Type in chat:
   ```text
   !Build a cozy wooden cottage with a glowing garden and interior right in front of me
   ```

---

## macOS / Linux Manual Launch
1. Build the plugin and copy the JAR into your PaperMC 26.3 `plugins/` folder:
   ```bash
   cd plugin && ./gradlew build && cd ..
   ```
2. Copy `.env.example` to `.env` and fill in your API key.
3. Build and start the Bridge:
   ```bash
   cd bridge && npm install && npm run build && node dist/server.js
   ```
   *(On non-Windows platforms, `mc_take_photo` automatically falls back to the built-in top-down voxel map renderer.)*

---

## Switching / Adding LLM Providers

Use `set-provider.ps1` (or `node bridge/provider-config.mjs`)—Direct Mode reads the updated config on the next turn without restarting Bridge:

```powershell
.\set-provider.ps1 -List
.\set-provider.ps1 cerebras
.\set-provider.ps1 opendesign      # DeepSeek V4.1 Flash (OpenDesign Go, OPENDESIGN_API_KEY)
.\set-provider.ps1 opencode-go     # OpenCode Go (OPENCODE_GO_API_KEY or OPENCODE_API_KEY; auto x-opencode-session header)
.\set-provider.ps1 openrouter      # OpenRouter (OPENROUTER_API_KEY)
.\set-provider.ps1 openrouter -Model "deepseek/deepseek-r1"   # Any OpenRouter model ID
.\set-provider.ps1 commandcode
```

You can also switch models directly **in-game** with `/mh model` (clickable chat menu + Tab completion) or from the live Telemetry Dashboard (`http://127.0.0.1:25581/`). Any model on an existing provider can also be selected dynamically on the fly—for example:
- `/mh model opencode-go/kimi-k2.5`
- `/mh model openrouter/anthropic/claude-sonnet-4.5`
- `/mh model openrouter/<any-model-id>`

To register any HTTPS OpenAI Chat Completions-compatible provider (OpenAI, OpenRouter, Groq, DeepSeek, etc.):
```powershell
.\set-provider.ps1 myprovider -Model "your-model-id" -BaseUrl "https://api.example.com/v1" -ApiKeyEnv "MY_PROVIDER_API_KEY"
```
Put `MY_PROVIDER_API_KEY=...` in `.env` and select it with `.\set-provider.ps1 myprovider`.

---

## Basic Usage (In-Game)

1. **Build where you are looking**: Look at an open spot and type `!<prompt>` in chat:
   ```text
   !Build a cozy wooden cottage with a glowing garden and interior
   !Create a playable 3-stage neon parkour minigame with jump pads and a finish fireworks trigger
   ```
2. **Iterate naturally**: Follow up in the same conversation—MinecraftHarness remembers your recent builds (`s1`, `s2`, ...) so you can walk around and still edit them:
   ```text
   !Add a second-floor balcony and warm lanterns around the entrance
   !Lower that house by 2 blocks
   ```
3. **Quick adjustments & undo**:
   - `/mh shift -3` — Move the last build down 3 blocks without rebuilding
   - `/mh undo` — Restore the terrain & remove entities cleanly
   - `!new` — Start a fresh conversation session
4. **Switch AI models live**:
   - Type `/mh model` in chat for a clickable menu, or specify any model directly (e.g. `/mh model cerebras`, `/mh model opendesign`, `/mh model opencode-go/kimi-k2.5`, `/mh model openrouter/deepseek/deepseek-v3.2`).
5. **Watch live reasoning & metrics**:
   - Open `http://127.0.0.1:25581/` in your browser to see live reasoning tokens, TTFT, TPS, prompt cache hit rate, captured screenshots, and a model/thinking selector.

---

## Long Prompts (URL / Local File)

Minecraft chat is limited to 256 characters, so long prompts can be loaded instead of pasted.

**From a URL** (`@https://...`): the text is downloaded and used as the prompt. Words after the URL are appended to the end of the downloaded text:
```text
/mh @https://temp.ht1.top/abc123
/mh buildat -500 -60 -500 64 36 64 @https://temp.ht1.top/abc123 Focus on interiors
/mh buildaround -500 -60 -500 150 80 @https://temp.ht1.top/abc123
!@https://temp.ht1.top/abc123
```

**From disk** (`@<name>`): reads `plugins/MinecraftHarness/prompts/<name>.md` (a trailing `.md` is optional):
```text
/mh @oasis-lobby
/mh buildat -500 -60 -500 64 36 64 @oasis-lobby
/mh buildaround -500 -60 -500 150 80 @oasis-lobby-radius150
```
See `examples/prompts/oasis-lobby.md` (64×36×64 box) and `examples/prompts/oasis-lobby-radius150.md` (radius 150 city) for complete example prompts.

Downloads run asynchronously and then go through the normal prompt pipeline. If loading fails, the reason is shown in chat and nothing is built.

**Security guards**: https only; 64 KB size cap (also applied to decompressed gzip bodies); 10 s timeout; at most 3 redirects with every target re-validated; `text/*` and `application/octet-stream` (and a missing Content-Type) accepted, but the body must be strict UTF-8 and may not contain control characters other than tab/CR/LF; private / loopback / link-local / documentation / reserved and NAT64-mapped IPs are rejected after DNS resolution (SSRF protection). Local `@name` files must resolve inside `plugins/MinecraftHarness/prompts/` even through symlinks. Restrict hosts with `promptUrl.allowedHosts` in `plugins/MinecraftHarness/config.yml` (empty = any https host).

**Known limitation**: the DNS answer is checked before connecting, but `HttpURLConnection` resolves the host again when it connects, so validation and connection are not atomic (DNS-rebinding TOCTOU). Pinning the validated IP would break SNI/certificate hostname verification with the standard client, so it is not attempted. For strict deployments, set `promptUrl.allowedHosts` to the hosts you trust.

---

## In-Game Commands
- `!<prompt>` or `/mh <prompt>` — Build, edit, or create minigames at your gaze target
- `/mh @<url|name>` or `!@<url|name>` — Load a long prompt from an https URL or `plugins/MinecraftHarness/prompts/<name>.md` (extra words after the reference are appended)
- `/mh model [name]` — Show clickable model selector in chat or switch active provider/model live (e.g. `/mh model cerebras`, `/mh model opendesign`, `/mh model opencode-go`, `/mh model openrouter/deepseek/deepseek-v3.2`)
- `/mh key <provider> <api-key>` — Save a provider API key to `plugins/MinecraftHarness/config.yml` for Standalone Single-JAR Mode
- `!new` / `/mh session list|use <name>` — Reset or switch conversation sessions for your player
- `/mh undo` / `/mh reset` — Restore terrain & remove spawned entities cleanly
- `/mh shift <du>` / `/mh shift <dr> <du> <df>` — Shift the most recent structure by an offset (e.g. `/mh shift -3` lowers it by 3 blocks)
- `/mh buildat <x> <y> <z> <w> <h> <d> <prompt...>` — Build at an exact world region: `(x,y,z)` is the minimum corner and `w/h/d` are positive sizes along `+X/+Y/+Z` (inclusive: `x..x+w-1`, `y..y+h-1`, `z..z+d-1`). The plugin enforces the bounds and discards out-of-region blocks (count is logged). Sides ≤ 256, volume ≤ 1,000,000. Commands, command blocks, and datapacks are disabled while the region is active. buildat builds are undoable, shiftable, and appear in recent structures.
- `/mh buildaround <cx> <y> <cz> <radius> <height> <prompt...>` — Build inside a horizontal cylinder: `(cx,cz)` is the center, `y` is the lowest layer, `radius` is the horizontal radius, `height` counts layers upward. A block is allowed only when `(x-cx)^2 + (z-cz)^2 <= radius^2` and `y <= Y <= y+height-1`; the circular test is enforced (`radius` ≤ 150, `height` ≤ 128, circular volume ≤ 6,000,000). Out-of-circle blocks are discarded and counted. Same command/datapack restrictions, undo, shift and recent-structure behavior as buildat.
- Safe guards for very large builds: each tool batch is capped at 500,000 expanded placements and a build session at 1,500,000 placements; excess placements are skipped, counted and reported in the batch response.
- `/mh film on|off` — Clean recording mode (hides BossBar/ActionBar HUD, chat echoes, and command feedback)
- `/mh cam orbit [radius] [height] [speed]` | `/mh cam dolly` | `/mh cam off` — Smooth cinematic camera rig
- `/mh hud on|off` | `/mh hud reasoning on|off` — Toggle in-game AI Telemetry BossBar & live reasoning ActionBar
- `/mh fx on|off` | `/mh fx sound on|off` — Toggle VFX / SFX
- `/mh speed <turbo|fast|cinematic>` — Adjust block placement speed (`fast` default)
- `/mh reasoning <off|minimal|low|medium|high>` — Set model `reasoning_effort` (`low` default)
- `/mh status` / `/mh stop` — Inspect status or halt active build

---

## Security & Minecraft EULA Notice
- **Local / Trusted OP Use Only**: MinecraftHarness allows the AI to execute server commands (`mc_exec_commands`), wire command blocks (`mc_place_command_chain`), and deploy datapacks (`mc_function_pack`) with server console privileges.
  - All local sockets (`25580`, `25581`, `25582`, `18789`) bind strictly to `127.0.0.1`. **Never expose these ports to a public network or install this plugin on an untrusted public server.**
  - In-game triggers require the `minecraftharness.use` permission (defaults to `op`).
- **Minecraft EULA**: Running `server/setup-server.ps1` downloads PaperMC 26.3 and writes `eula=true` to `server/eula.txt`. By running it, you indicate your agreement to the [Minecraft EULA](https://aka.ms/MinecraftEULA).

---

## 日本語クイックスタート

**MinecraftHarness** は、マイクラ Java 版 **26.3**（MOD不要・シェーダー対応）のチャット欄に `!作りたいもの` と打つだけで、視線の先にAIがオリジナル建築・内装・コマンドブロック製ミニゲームをリアルタイム生成してくれる PaperMC プラグイン＋Node.js ブリッジです。

### 必要環境
- **Java 25 以上** / **Node.js 20 以上** / **Minecraft Java 26.3**（PaperMC 26.3 build 273 + Java 25 で、プラグイン読込・Brigadier 検証・world 座標建築・データパック形式判定・undo を確認済み）
- Cerebras・OpenCode Go・OpenRouter・OpenDesign Go などの OpenAI 互換 API キー（OpenClaw モード標準／OpenClaw 未導入環境では `.\restart-all.ps1 -Direct` で自動スタンドアロン起動）

### JAR 単体で動かす場合（Node.js 不要・Mac / Linux / レンタルサーバー対応）
1. [GitHub Releases](https://github.com/ykundesu/MinecraftHarness/releases) から `MinecraftHarness-*.jar` をダウンロードし、PaperMC / Purpur の `plugins/` フォルダへ配置して起動
2. サーバーコンソールまたはゲーム内チャット（OP権限）で API キーを設定（または `plugins/MinecraftHarness/config.yml` に直接記入）：
   ```text
   /mh key cerebras <APIキー>
   /mh model
   ```
3. そのままチャットで `!目の前に秘密基地作って` と話しかけるだけで動きます！（Node.js Bridge / OpenClaw が接続された場合は自動で Bridge モードへ切り替わります）

> **再試行とトークン上限**: 建築依頼なのに tool call 無しのテキストだけで終わった場合や、出力トークン上限で応答が打ち切られた場合（`finish_reason=length`）、そのテキストは完了として表示せず、是正メッセージを追加して最大3回まで自動再試行します。1回あたりの出力上限は `standalone.maxCompletionTokens`（既定 `65536`）で変更でき、プロバイダが上限超過を返した場合は自動で半減して再試行します。`finish_reason` はサーバーログと HUD に表示されます。

### 3ステップ起動（Windows・OpenClaw / ダッシュボード込みフル構成）
1. ルートの `.env.example` を `.env` にコピーし、`CEREBRAS_API_KEY=...` 等の API キーを記入
2. PowerShell で以下を実行（初回は PaperMC ダウンロード・ビルドまで自動完了します）：
   ```powershell
   .\restart-all.ps1
   ```
3. マイクラで `localhost:25565` に接続し、PaperMC コンソールで `op <自分のMCID>` を実行したら準備完了！

### 簡単な使い方（ゲーム内）
- **視線の先に建築・ミニゲーム生成**: 作りたい場所を見て、チャットに `!` 付きで話しかけます
  ```text
  !目の前に温泉付きの和風旅館を作って
  !ジャンプ台とゴール演出つきの遊べるアスレチックを作って
  ```
- **続けて修正・アレンジ**: 前の建築を覚えているので、移動した後でもそのまま追加指示できます
  ```text
  !さっきの建物の屋根をもう少し高くして、入口に提灯をつけて
  !全体を2ブロック下げて
  ```
- **よく使うコマンド**:
  - `/mh key <provider> <APIキー>` — JAR 単体モード用の API キーを設定（`cerebras` / `opencode-go` / `openrouter` / `opendesign` / `commandcode`）
  - `/mh model` — チャット上のクリックメニューで AI モデルを即切替（`/mh model openrouter/<任意のモデルID>` や `/mh model opencode-go/<モデルID>` も可）
  - `/mh undo` — 直前の建築・エンティティをきれいに元に戻す
  - `/mh shift -3` — 直前の建築を丸ごと下へ 3 ブロック移動（`/mh shift <右> <上> <前>`）
  - `/mh buildat <x> <y> <z> <w> <h> <d> <指示...>` — 範囲を座標で固定して建築。`(x,y,z)` が最小コーナー、`w/h/d` は `+X/+Y/+Z` 方向の正のサイズ（両端含む: `x..x+w-1`, `y..y+h-1`, `z..z+d-1`）。範囲外ブロックはプラグインが破棄し、件数をログに残します。各辺 256・体積 1,000,000 ブロックまで。実行中はコマンド／コマンドブロック／データパックを無効化。undo・shift・直近構造の対象になります
  - `/mh buildaround <cx> <y> <cz> <半径> <高さ> <指示...>` — 中心と半径で円柱状の範囲を指定して建築。`(cx,cz)` が水平中心、`y` が最下層、`半径` が水平半径、`高さ` は上方向のブロック数。`(x-cx)^2 + (z-cz)^2 <= 半径^2` かつ `y <= Y <= y+高さ-1` のブロックだけ許可され、円形判定はプラグインが強制します（半径 ≤ 150、高さ ≤ 128、円柱体積 ≤ 6,000,000）。範囲外は破棄・件数記録。buildat と同じくコマンド等の無効化、undo・shift・直近構造の対象です
  - 巨大建築の安全弁: 1ツールバッチあたり 500,000 配置、1ビルドセッションあたり 1,500,000 配置で打ち切り、超過分は件数として応答に含まれます
  - `/mh @<URL|名前>` / `!@<URL|名前>` — 長文プロンプトを読み込み（下記参照）
  - `!new` — 会話履歴をリセットして新しい話題に切り替える
  - `/mh reasoning <off|low|medium|high>` — AI の思考量（`reasoning_effort`）を変更
  - `/mh film on` / `/mh cam orbit` — 録画向けの HUD 非表示・自動周回カメラ
  - `/mh status` / `/mh stop` — 現在の動作モード（`OpenClaw` / `Direct AI` / `Standalone`）確認やビルド中断
- **ライブダッシュボード**: ブラウザで **`http://127.0.0.1:25581/`** を開くと、AIの思考テキスト・TTFT・TPS・出力トークン数・キャッシュヒット率・スクショ・モデル切替をリアルタイムで確認できます（推論やツール呼び出しが動いている間はタイムアウトで切れないアイドル監視方式）。

### 長文プロンプト（URL / ローカルファイル）

マイクラのチャットは256文字までなので、長いプロンプトは貼らずに読み込めます。

- **URL から**: `@https://...` で本文をダウンロードします。URL の後ろに続けた文章は本文の末尾に追記されます。
  ```text
  /mh @https://temp.ht1.top/abc123
  /mh buildat -500 -60 -500 64 36 64 @https://temp.ht1.top/abc123 内装を重点的に
  /mh buildaround -500 -60 -500 150 80 @https://temp.ht1.top/abc123
  !@https://temp.ht1.top/abc123
  ```
- **ローカルファイルから**: `@<名前>` で `plugins/MinecraftHarness/prompts/<名前>.md` を読み込みます（末尾の `.md` は省略可）。
  ```text
  /mh @oasis-lobby
  /mh buildat -500 -60 -500 64 36 64 @oasis-lobby
  /mh buildaround -500 -60 -500 150 80 @oasis-lobby-radius150
  ```
  例: `examples/prompts/oasis-lobby.md`（64×36×64 矩形版）、`examples/prompts/oasis-lobby-radius150.md`（半径150の都市版）

ダウンロードは非同期で実行され、その後は通常のプロンプト経路に流れます。読み込みに失敗した場合は理由がチャットに表示され、建築は開始されません。

**セキュリティ**: https のみ許可、64KB 上限（gzip は展開後サイズで判定）、10秒タイムアウト、リダイレクト最大3回（各リダイレクト先を再検証）、`text/*` と `application/octet-stream`（Content-Type 無しも可）を許可する代わりに本文は厳密 UTF-8 かつタブ・CR・LF 以外の制御文字を拒否、DNS 解決後のプライベート／ループバック／リンクローカル／ドキュメント用／予約／NAT64 マップ先 IP を拒否（SSRF対策）。ローカルの `@名前` は symlink 経由でも `plugins/MinecraftHarness/prompts/` 内に解決されることを確認。許可ホストは `plugins/MinecraftHarness/config.yml` の `promptUrl.allowedHosts` で制限できます（空なら全 https ホスト）。

**既知の制限**: 接続前に DNS 解決結果を検査しますが、`HttpURLConnection` は接続時にホストを再解決するため、検証と接続はアトミックではありません（DNS リバインディングの TOCTOU）。検証済み IP への接続固定は SNI／証明書のホスト名検証を壊すため実装していません。厳格に運用する場合は `promptUrl.allowedHosts` で信頼ホストのみに制限してください。

---

## License
Released under the [MIT License](LICENSE).
