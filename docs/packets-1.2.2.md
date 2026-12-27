# Bedrock 2259 appearance and crafting changes

## Skin approvals

On startup Steorra creates `skins/approved.json` in the server working directory. The default is `{"models":[],"pieces":[]}`. Edit the file locally and restart the server to apply changes. An invalid catalogue disables both lists. Keep the file writable only by trusted server administrators.

The same policy applies to login and live skin changes. Steorra builds a new resource patch, model, piece list, identifiers and trust flags. It discards geometry, animations, tint overrides, profile hashes and pack details supplied by clients. It never loads a file using a player-supplied path.

- Standard wide and slim skins work with no approvals. Classic images can be 64x32, 64x64 or 128x128. Approved persona skins can also be 256x256.
- Cape data must be a 64x32 or 128x64 RGBA texture. Invalid cape dimensions remove the cape.
- An unknown custom model uses standard player geometry. A client claiming an approved name receives only the model stored on the server. Players keep their connection.
- Persona uses a list of up to 32 approved piece IDs. Unknown IDs or repeated piece types cause the appearance to fall back to the default player. The server supplies the pack UUID, type, default flag and product ID. Clients must have access to the corresponding assets. Approval is server-wide and does not establish marketplace ownership.

### Approve a model

Review the model in a trusted editor first. Check its visible size, bones and attachments. A server administrator can still approve an oversized model. Copy the reviewed model object from the `minecraft:geometry` array into `models`. Use a unique `description.identifier` such as `geometry.club.uniform`. The `geometry.humanoid.` prefix is reserved. Include the complete bone list. Steorra emits the Bedrock 1.12.0 geometry format. The limit is 128 bones and 128 KiB per model, with a 4 MiB limit for the catalogue.

### Approve persona pieces

Add one record per approved piece to `pieces`. The example uses placeholder identifiers. Replace them with the real identifiers from the reviewed content.

```json
{
  "models": [],
  "pieces": [
    {
      "id": "example_hair",
      "type": 14,
      "pack": "00000000-0000-0000-0000-000000000000",
      "default": false,
      "product": ""
    }
  ]
}
```

Use [protocol 2259 piece types](https://github.com/Mojang/bedrock-protocol-docs/blob/v1.26.70/json/persona__PieceType.json). Type 14 denotes hair. Approve every piece in the intended outfit.

## Stack requests

The server keeps the legacy transaction path enabled. Standalone and embedded requests support 2x2 hand grids, 3x3 crafting tables, recipe-book crafting, unfiltered optional recipes and creative catalogue selection. A request must identify the advertised recipe, consume the correct ingredients and transfer the entire output to valid slots. Manual and automatic crafts use the same inventory checks and cancellation events as conventional transactions.

Client recipe descriptors and deprecated output hints never grant items. Steorra rejects unsupported workstation actions including grindstone, loom and disc press, filtered text recipes, unknown network IDs and creation without a matching recipe. Existing workstation forms remain separate. Stack requests still use unnumbered inventory stacks.

## Client checks

1. Join with an ordinary skin and cape. Change skins with another player watching.
2. Check an approved model and a complete approved persona outfit. Verify an unapproved appearance falls back.
3. Craft planks by hand and bread at a table. Split and repeat the output, reconnect and check ingredient totals.
4. Pick a creative item and switch to survival. Verify the creative action no longer works.
