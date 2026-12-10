# 48 Eldridge · ideas for Gemini

A short list of things Google's Gemini model could do with this television. The lookbook and the themes are already in the repo. The model calls are not: nothing here phones a model, and no key is stored.

Each idea is marked **easy**, **medium** or **hard**, and says whether a stub is already in the tree.

## Easy

**Backgrounds from a prompt.** Ask for a matte 16:9 field — warm paper, one sea-glass line, nothing busy in the top quarter or the bottom quarter — and drop the file in `Images/`. `python3 Images/filter.py` scores it, and `--sync-theme` prepares the Frame theme.

*Stub.* The folder, the rules and the filter are in place. Nothing calls a model.

**A daily puzzle.** Once each morning, a short question in the voice of the Puzzle study, written into `eldridge/views/puzzles.js` as one more object with `question` and `answer`. The study already hides the answer and picks the question from the date.

*Stub.* Eight questions ship in that file and rotate by the date. The list is local.

**The day in one line.** "Bitcoin is a little higher, the light is pale, and nothing needs you yet." The Tide study builds that sentence from `eldridge/views/markets.js` and `weather.js`. A model could write a better sentence from the same two objects and replace `Eldridge.tideLine`.

*Stub.* The sentence is a local template over the sample figures. It is labelled sample on the study.

## Medium

**Mood-matched wallpaper.** Time of day plus the sample sky picks which ready picture Frame opens on. Morning wants the paler files; after dark, a picture whose manifest `overlay` is `paper`.

*Stub.* Frame walks `manifest.ready` in order and changes picture every 20 seconds in the live study. It does not choose by mood. The theme rotates every 10 minutes in filename order.

**A morning card.** One screen with the time, today's question and the one-line day, instead of three studies. The pieces already exist in Still, Puzzle and Tide. Composing them is a layout, not a new feed.

*Not built.* The three studies stay separate so each can be chosen on its own.

**A Sunday palette.** Once a week, a model proposes a new accent in the sea-glass family and rewrites the one colour in `eldridge/views/shared.css`. The rest of the page stays paper and ink.

*Not built.* The accent is `#3c6e73` until someone changes it by hand.

## Hard

**A model on the television.** Gemini in the room: a question from the remote, an answer on the glass, the puzzle written overnight. That needs a companion on the network. The launcher in this repo has no Internet permission, and a key does not belong in the tree. A small machine in the house can write `puzzles.js`, `markets.js` and `weather.js`; the studies only read those files.

*Not built.*

**"What's on tonight."** A sentence that names one of the dock apps and a reason. The Focus study is the layout for it (`Nothing playing` until a real session exists). Choosing a title means knowing what the apps are offering, which those apps do not give the launcher.

*Stub.* Focus is the quiet layout, with Apple TV marked in the dock. It does not read a player.

## What the sample data is

`markets.js` holds Bitcoin, ether and the S&P as plain numbers and a short series, with `source: "sample"`. `weather.js` holds one sky for Eldridge. Replacing either object is the whole integration. The Ledger and Weather studies render whatever those objects say, and they say on screen that the figures are a sample.
