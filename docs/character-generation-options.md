# Photo → anime character: options (for your approval)

M2 ships only the **local toon filter**. It runs on the phone, costs nothing and uploads nothing.
It is **not** AI anime: it smooths colours and draws comic-style outlines. Nothing below is enabled.

| Option | Quality | Cost | Privacy | Status |
|---|---|---|---|---|
| A. Local toon filter (shipped) | Low–medium: a "cartoon photo", not anime | ₹0 | Photo never leaves the phone | ✅ In M2 |
| B. Draw/commission your art, import in Studio | Best, fully yours | ₹0 if you draw | Stays on phone | ✅ Works now ("Add my anime character") |
| C. On-device AI model (AnimeGANv2 / similar) | Medium–good | ₹0 | On phone | ❌ Model licence is **non-commercial only**; no ready Android (TFLite) version found; adds ~10–40 MB |
| D. MediaPipe Face Stylizer | Medium, face only | ₹0 | On phone | ⚠️ Needs a custom-trained anime style; research only |
| E. Gemini image generation (cloud) | Good | Free tier unclear; may need billing | **Photo is uploaded to Google**; free-tier data may be used to improve products | ❌ Needs your explicit consent + API key (M4 topic) |

**Recommendation:** keep A + B now. Revisit E only in M4, if you agree to the upload and cost terms.

Sources:
- AnimeGANv2 (licence: non-commercial): https://github.com/JingGu101/AnimeGANv2 · https://huggingface.co/vumichien/AnimeGANv2_Shinkai
- TFLite cartoonizer example: https://blog.tensorflow.org/2020/09/how-to-create-cartoonizer-with-tf-lite.html
- MediaPipe Face Stylizer: https://research.google/blog/mediapipe-facestylizer-on-device-real-time-few-shot-face-stylization/
- Gemini pricing / free tier: https://ai.google.dev/gemini-api/docs/pricing · https://discuss.ai.google.dev/t/free-tier-api-image-generation/177423
