# Photo food scanning

A photo in, a reviewed list of foods out. The model does the recognising; the numbers come from
your own food table wherever a name matches.

Off by default. It needs an API key the user owns, and it is the only feature in CALTRACKER where
something leaves the device.

## Why the split

Asking a vision model "how many calories in this photo" produces a confident number that is often
wrong, and the portion is the worst part: a model guessing grams of sambar is worse than the mess
menu sitting in the app. So:

1. **Recognition.** The model names the foods and estimates the portion in grams. It is told not to
   describe the photo and not to give advice. It may return its own macros, and they are kept as a
   fallback only.
2. **Matching.** Each name is matched against the 4,888-entry Indian food table plus the user's own
   foods. A match means the macros come from the table, scaled by grams with the same prep rule the
   rest of the app uses.
3. **Review.** Every row shows whether its numbers came from the table or from the model, and the
   person edits the portion, untick rows, or point an unmatched row at the right table entry. The
   log button is the only thing that writes to the log; nothing is logged from the scan itself.

## Matching rule

In `src/engine/photoScan.ts`, first hit wins:

1. exact name, alias, or bracketed alias, after normalising case and punctuation
   (`thayir sadam` → `Curd Rice (Thayir Sadam)`);
2. the recognised name equals a food's *headline*, its name up to the first bracket, slash or comma
   (`idli` → `Idli (Steamed)`, `chapati` → `Chapati / Phulka (...)`). Counts are ignored, so
   `2 idli` lands here too;
3. the recognised words appear as an unbroken run inside a food's name or alias, and one candidate
   beats every other food on fewest extra words, then shortest name.

A tie at step 3 means the name is ambiguous (`dosa` on its own), and an ambiguous name is treated
as **no match**, so the row stays a labelled estimate. That is deliberate: a wrong match would put
the wrong macros in the log with no warning on the row. The review screen's "Match" button is one
tap away for exactly this case.

## The provider

`VisionProvider` is a small interface: build the request, read the text back out. One implementation
ships, `GEMMA_PROVIDER`.

- Model: `gemma-4-26b-a4b-it` by default, `gemma-4-31b-it` selectable in Settings.
  Read from Google's Gemma docs, "Run Gemma with the Gemini API" (https://gemma.ai/deployment/gemini-api/),
  which lists both identifiers as the models the Gemini API hosts, with image input through
  `generateContent`.
- Endpoint: `POST https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent`
- Auth: the `x-goog-api-key` header, which is what the Gemini API reference documents. The key is
  never put in the URL, so it does not end up in a referrer, a proxy log or a screenshot.
- Key: created by the user at https://aistudio.google.com/apikey, pasted into Settings, stored in
  the browser's IndexedDB key-value store. It is deliberately **not** part of `AppSettings`, so it
  is never written into a JSON backup. A restore therefore clears it.

### Adding another vision model

Write one more object implementing `VisionProvider` (an endpoint, a request body, and a way to pull
the text out of the response), register it in `VISION_PROVIDERS`, and add its id to the settings
picker. The prompt, the parser, the matching, the review screen and the tests do not change.

Kimi (Moonshot) is **not** wired up: its API is prepaid with a $1 minimum top-up and, per Moonshot's
pricing and rate-limit pages, there is no free tier for the API (the free Kimi product is the
consumer app, not the API). If that changes, or the user is willing to top up, Kimi K3 accepts image
input on an OpenAI-compatible endpoint and fits the same interface.

## What is verified, and what is not

Verified in CI (`src/engine/__tests__/photoScan.test.ts`): parsing the model's reply in its awkward
shapes, the matching rule including the ambiguous case, macros coming from the table rather than the
model, the estimate path, portion edits, the log-entry shape, and the request itself (URL, header,
image part, prompt) against a stubbed `fetch`, plus the error paths for a rejected key, rate
limiting, a network failure and a photo with no food in it.

Not verified, and cannot be without a real key and a real photo: whether the model's recognition is
any good on the user's food, and what Google actually returns for a given image. The request shape
is pinned to Google's documentation; the response parser is pinned to the documented
`candidates[].content.parts[].text` shape.

## Cost and quota

Google's rate-limit page does not publish a Gemma-specific free allowance, so the honest statement
is: calls are billed against whatever quota and tier the user's own key and project have, visible in
Google AI Studio. The screen does not claim the feature is free.
