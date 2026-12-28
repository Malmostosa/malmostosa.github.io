# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Stack
A static HTML/CSS/JS page served by a small local Python server that talks to Ollama on the same machine.

## Users
One person, the owner, working on their own laptop. They have received an Instagram DM and want a reply in their own voice that keeps the conversation going.

## Product Purpose
Malmostosa reads the owner's Instagram chat history from the official JSON export. When the owner pastes a received message and picks the contact, it suggests a few replies written in the owner's style, ranked by how likely each one is to get a reply. Success means the owner copies a suggestion and gets an answer back.

## Positioning
The ranking comes from the owner's own history, using what actually got a reply from that specific person, rather than from generic advice. Everything runs locally, so the chats never leave the laptop.

## Operating Context
- The owner uses it alongside the Instagram app, typically at night or in short bursts.
- Data comes from the Instagram "Download your information" JSON export: `messages/inbox/<thread>/message_N.json`.
- AI runs through Ollama on the CPU only (Intel Iris Xe, 16 GB RAM). Generation takes from tens of seconds up to about a minute.

## Capabilities and Constraints
- Contact picker, a field for the received message, 3–5 ranked suggestions with an estimated reply probability and a short reason, and a copy button.
- The tool never sends anything to Instagram.
- Chat text must never go to a cloud API.
- A "Malmostose" section lists accounts the owner follows that don't follow back (following minus followers, from the export), newest first, each with a link to the profile.
- Import: the owner drops the export zip(s) or the extracted folder into `export/` and presses "Ricarica export". With `export/` empty, the app shows example data and says so.
- An "Analytics" section shows statistics on 1:1 chats, counted locally (`analytics.py`): messages per month, mine vs. theirs; when the owner writes (day × hour); who they talk to most; who starts conversations; response times; chats left on the owner's unanswered message; most-used words and emoji.
- Theme: dark (default), light, or system, chosen in Settings and saved in the browser.
- With `export/` empty, the app runs on a synthetic export (`demo.py`) through the same parser.
- Open: the follower overview and comparison with public profiles are possible later sections.

## Brand Commitments
- The name is **Malmostosa**, the owner's own clothing line.
- The binding visual references are the owner's garments: black base, hot pink, white dry-brush script ("L'ho fatta"), pink drippy spray-paint lettering ("SORRIDERLA" with a dripping smiley), pink rhinestone lettering ("sei MALMOSTOSA"), and a grumpy-girl line mascot with a messy bun and crossed arms.
- Source images are in the conversation uploads.

## Evidence on Hand
No chat export has been provided yet. The UI must not present invented contacts or statistics as real data; any demo content is labeled as such.

## Product Principles
1. The owner's voice comes first: a suggestion that doesn't sound like them has failed.
2. Show the reason behind each score, so a number never stands alone.
3. The data stays private and local.
4. Waiting time is honest: show progress, never a fake instant result.
