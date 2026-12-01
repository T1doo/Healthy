# 豚豚 animated sticker packs

Packs ship inside the app under `app/src/main/assets/stickers/`.

```
app/src/main/assets/stickers/
  packs.json
  daily/            one folder per pack; the folder name is the pack id
    cover.webp      small icon for the panel tab (can be one of the stickers)
    morning.webp    animated WebP (preferred) or GIF, transparent background
    ...
```

`packs.json` lists the packs in panel order:

```json
{
  "packs": [
    {
      "id": "daily",
      "name": "豚豚日常",
      "cover": "cover.webp",
      "stickers": [
        { "id": "morning", "file": "morning.webp", "caption": "早上好" }
      ]
    }
  ]
}
```

Rules for each sticker file:
- Square, 240 x 240 px, transparent background, animated WebP (or GIF), loop forever.
- Keep each file under about 300 KB; 12 to 24 frames is plenty.
- Draw any caption text into the image itself. `caption` is only used for accessibility.
- Never rename or remove a sticker id once released: old chat messages refer to it by `pack` + `id`.
- 豚豚 rules from README.md apply: the sprout on the head is the signature, no fruit on the head.
