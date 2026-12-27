# Phase 4 | Steorra 0.1.16

## Configuration

Stop the server before replacing the JAR. Back up the current JAR and steorra.yml. Existing configurations keep working with defaults. To change them, merge this top-level section into steorra.yml and restart.

```yaml
network:
  max-players: 100
  whitelist-enabled: false
  whitelist: []
  login-queue-size: 32
  queue-timeout-seconds: 15
  packets-per-second: 300
  datagrams-per-ip-second: 2000
  offline-packets-per-bucket-second: 32
  offline-packets-global-second: 512
  connections-per-ip-minute: 30
  protocol: 2259
```

For a private server, replace the two whitelist settings with your own entries.

```yaml
  whitelist-enabled: true
  whitelist:
    - "xuid:1234567890123456"
    - "Example Player"
```

Use verified Xbox user IDs for accounts that may change names. Player names match case-insensitively. An enabled empty whitelist denies all new logins. Neither whitelist membership nor a plugin permission bypasses the player cap.

## Authentication

Both transports require full online authentication. Steorra accepts RS256 multiplayer tokens from the Minecraft issuer for the multiplayer audience and verifies ES384 client data against the authenticated key. An invalid token fails login even if the request also carries a valid certificate.

Legacy logins require a three-entry ES384 certificate chain anchored to Mojang. Every entry must include an unexpired integer `exp` in Unix seconds. An optional `nbf` must already have been reached. Keep the host clock synchronized. Missing expiry or a future start time rejects the login.

RakNet requires the encrypted client handshake before resource packs. NetherNet checks that the validated transport identity matches the login key before resource packs.

## Admission

RakNet and NetherNet share the same limit. Authentication has 32 concurrent slots. After identity verification, the whitelist is checked before sending resource packs. After pack negotiation, each account may hold one admission or queue entry. A slot stays reserved through terrain preparation and play. Disconnecting releases it.

The queue is first-in, first-out. The client stays on its loading screen until a slot opens or the timeout expires. There is no position display. A client can time out sooner than the configured server limit. Set login-queue-size to 0 for immediate rejection when full.

| Setting | Range | Scope |
|---|---|---|
| max-players | 1–10000 | Shared player slots. RakNet also has a 1024-session ceiling including pending connections. |
| login-queue-size | 0–1024 | Shared waiting slots |
| queue-timeout-seconds | 1–120 | Maximum queue wait checked on transport maintenance |
| packets-per-second | 30–10000 | Decoded game packets per session |
| datagrams-per-ip-second | 100–100000 | Connected RakNet UDP datagrams per IP |
| offline-packets-per-bucket-second | 1–256 | Offline requests in one shared address bucket |
| offline-packets-global-second | 1–100000 | Offline requests across all buckets |
| connections-per-ip-minute | 1–10000 | RakNet session opens and NetherNet channel activations per IP |
| protocol | 2259 | Bedrock 1.26.70 codec |

The configured protocol must match the installed codec. Both network negotiation and login enforce that version. Changing the number cannot add support for another client version.

## Traffic and gameplay

RakNet server-list pings and both opening requests share two rolling one-second limits. The defaults allow 32 requests per address bucket and 512 across the server. Addresses hash into 1,024 fixed buckets, so unrelated clients can share a limit. Excess requests are silently dropped before a reply or session allocation. Each admitted request counts even if it later fails validation. A busy server list can delay new joins. Check discovery and connection retries during peak traffic before adjusting these settings.

Connected traffic uses refillable budgets. Several players sharing one IP also share its connection and datagram budgets. Excess UDP traffic is dropped. Malformed batches and excessive decoded traffic can disconnect a client. The server bounds packet size, inflated bytes, authentication work, partial messages, ordered frames and inventory transaction frequency.

Each session can process a burst of 80 inventory transactions (0x1E), with an allowance that refills at 80 per second. Steorra drops excess actions before applying them. A pending correction sends the authoritative inventory on drag stop or the next eligible player tick. These corrections share a budget of two per second. [Cursor drag messages](https://github.com/axolotl-pm/BedrockProtocol/blob/master/src/types/inventory/CursorItemDragState.php) (0x166) mark the start and end of a drag and cannot transfer items by themselves. The general packet and byte limits still apply.

Outgoing batches use a 128-byte compression threshold. A batch stays uncompressed when deflate would make it larger.

Movement distance uses elapsed server time alongside input sequence and collision checks. Melee hits are rechecked after damage callbacks. Inventory updates verify original stacks and balance changes before commit. Creative players can move unique items but cannot mint copies through creative transactions.

Before public deployment, test actual Bedrock logins on both transports, a full queue, shared-IP traffic, high-latency movement, knockback, crafting and any plugin-specific custom items. These controls do not provide upstream denial-of-service protection or guarantee that plugins cannot duplicate items.
