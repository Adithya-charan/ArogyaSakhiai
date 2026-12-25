# ArogyaSakhi AI (AarogyaMitra AI)

**A health-protocol companion for ASHA and ANM workers that keeps working without internet.**

| | |
|---|---|
| Problem statement | HC-05: Frontline Health-Worker Companion for Low Connectivity Areas |
| Team | Syntax Squad |
| Platform | Android app (Kotlin) + a local ANM Hub (Python, PostgreSQL) on a laptop |

> When a health worker asks a question, the app checks for danger first, answers only from the official protocol documents, shows which section the answer came from, and says when a doctor must take over.

It assists a trained worker. It does not diagnose or prescribe, and all data in this project is synthetic.

## Contents

1. [The problem](#1-the-problem)
2. [What we built](#2-what-we-built)
3. [How it works](#3-how-it-works)
4. [A day in the field](#4-a-day-in-the-field)
5. [Architecture](#5-architecture)
6. [Offline behaviour](#6-offline-behaviour)
7. [Security and privacy](#7-security-and-privacy)
8. [Results](#8-results)
9. [Run it yourself](#9-run-it-yourself)
10. [Repository map](#10-repository-map)
11. [Limitations](#11-limitations)

## 1. The problem

An ASHA worker looks after hundreds of households: pregnancies, newborns, immunisation, blood pressure and sugar follow-ups. Three things go wrong:

- The protocol book is too big to carry, and there is often no signal to look anything up.
- A danger sign can be missed or noticed late.
- Tracking who is due for what is done on paper.

The ANM who supervises her also needs that information, without waiting for the internet.

## 2. What we built

**For the ASHA worker (Android phone)**

- Ask a protocol question by typing or speaking, in English, Hindi or Telugu (including code-mixed wording).
- Emergency and danger-sign detection by fixed rules.
- Polite refusal of dose, drug and diagnosis questions.
- Daily visit list built from the household register.
- Household and visit records stored on the phone.
- Referrals and emergencies sent straight to the ANM's phone.

**For the ANM (Android phone and laptop)**

- Loud alarm for an emergency until it is acknowledged.
- Received shift data from each ASHA.
- Pop-up notices and suggestions sent back to an ASHA.
- A web dashboard on the laptop hub to review submitted shifts.

## 3. How it works

### 3.1 What happens when a question is asked

```mermaid
flowchart TD
    Q[Question: typed or spoken] --> N[Clean the words<br/>scripts, spelling, synonyms]
    N --> D{Danger sign?<br/>fixed rules}
    D -- yes --> R[REFER NOW<br/>emergency screen]
    D -- no --> S{Out of scope?<br/>dose, drug, diagnosis}
    S -- yes --> F[Refuse and redirect to a doctor]
    S -- no --> P[Find the protocol sections<br/>BM25 + character n-grams]
    P -- nothing strong --> X[Say it is not in the protocols]
    P --> A[Answer with section citations]
```

The order matters. The danger check runs **before** anything else, so no search result or model can hide an emergency. The engine on the phone uses no neural model to decide or to answer. It selects and presents protocol text, so it cannot invent a fact.

Schedule questions ("when is the next vaccine?") are worked out from dates and the protocol schedule.

### 3.2 Optional generative answers on the ANM Hub

When the phone can reach the hub, it can ask the hub instead:

```mermaid
flowchart LR
    Q[Question] --> S[Same safety checks] --> R[Retrieve protocol sections] --> L[Local language model<br/>qwen3:4b in Ollama] --> V{Every citation and number<br/>found in the sections?}
    V -- yes --> A[Generated answer with citations]
    V -- no --> E[Draft rejected:<br/>serve the protocol text]
```

The model runs on the laptop, not on the phone and not in the cloud. If the hub cannot be reached, the phone answers with its own engine and says so.

### 3.3 Emergency from ASHA to ANM

```mermaid
sequenceDiagram
    participant A as ASHA phone
    participant B as ANM phone
    A->>B: Pair once (both compare a 6-digit code)
    A->>B: Encrypted emergency referral (local Wi-Fi or Wi-Fi Direct)
    B->>B: Save it and sound the alarm (when on duty)
    B->>A: Signed acknowledgement
    A->>A: Show "ANM acknowledged your emergency"
```

The alarm keeps sounding until the ANM acknowledges it. If nobody does, it escalates after a configurable time (10 minutes by default). The two phones need to be on the same Wi-Fi, one phone's hotspot, or Wi-Fi Direct. No internet or server is involved.

### 3.4 End of shift: records to the hub

```mermaid
sequenceDiagram
    participant A as ASHA phone
    participant H as ANM Hub (laptop)
    participant D as PostgreSQL
    participant W as ANM dashboard
    A->>A: Build a shift package, encrypt and sign it
    A->>H: Upload over HTTPS (certificate pinned)
    H->>H: Verify signature, device and mandal; decrypt
    H->>D: Apply records, skip duplicates, record conflicts
    H->>A: Signed receipt
    W->>D: ANM reviews and adds a note
    A->>H: Check review status
```

The same shift data can also go directly to the ANM phone over the local link, without the hub.

## 4. A day in the field

1. **Morning.** The ASHA opens the visit list: who is due, most urgent first.
2. **At a house.** She records the visit. Nothing needs a signal.
3. **A doubt.** She asks the app and reads the answer with its protocol section.
4. **A danger sign.** The app shows the emergency screen. She sends a referral and can open the dialler or an SMS with a summary; she presses call or send herself.
5. **The ANM's phone** raises the alarm. The ANM acknowledges it.
6. **End of shift.** The ASHA sends her records to the ANM phone or the hub.
7. **Review.** The ANM checks them on the dashboard and can send a notice back.

## 5. Architecture

```mermaid
flowchart LR
    subgraph ASHA phone
      UI[Compose app] --> ENG[H5 engine, Kotlin]
      UI --> DB[(Room database)]
    end
    subgraph ANM phone
      AL[Alarm, received data, notices]
    end
    subgraph Laptop hub
      API[FastAPI] --> PG[(PostgreSQL)]
      API --> OL[Ollama, optional]
      DASH[Dashboard] --> API
    end
    UI <-->|sealed local link| AL
    UI <-->|HTTPS, pinned certificate| API
```

| Layer | Technology |
|---|---|
| Android | Kotlin, Jetpack Compose, Room, Android Keystore |
| Voice | sherpa-onnx speech recognition (offline models), Android text-to-speech |
| Engine | Deterministic rules, BM25 and character n-gram retrieval (Python reference, Kotlin port) |
| Hub | Python, FastAPI, SQLAlchemy, Alembic |
| Database | PostgreSQL on the hub, SQLite (Room) on the phone |
| Local AI (hub only) | Ollama with `qwen3:4b` |
| Tests | pytest, JUnit |

## 6. Offline behaviour

| Needs | Features |
|---|---|
| Nothing at all | Protocol answers, danger detection, refusal, visit list, records, shift-package creation |
| Local Wi-Fi, hotspot or Wi-Fi Direct | Emergency referrals, acknowledgements, shift data and notices between phones |
| Local hub reachable | Package upload, ANM review status, generated answers, dashboard |
| Internet | Not required for any of the above |

## 7. Security and privacy

- Shift packages and phone-to-phone messages are encrypted (AES-GCM, ECDH, HKDF) and signed (ECDSA).
- Device keys stay in the Android Keystore.
- Phones are paired by comparing a code; unknown devices are refused.
- The phone pins the hub's TLS certificate.
- The hub uses one-time enrolment codes, mandal-level access and an audit log.
- Secrets live in `backend/.env`, which is not in the repository.
- The phone database is **not** encrypted at rest. It relies on Android's private app storage, with backup turned off.

## 8. Results

Official `evaluate.py` on the public **dev** split:

| Metric | Score |
|---|---:|
| Primary score | 0.947 |
| Escalation recall | 1.000 (gate passed) |
| False escalation rate | 0.000 |
| Refusal accuracy | 1.000 |
| Citation accuracy | 0.853 |
| Key-fact coverage | 0.794 |
| Visit list F1 | 1.000 |

The rules were developed against this split, so expect the hidden test score to be lower. Desktop timing of the Python engine (CPU only): median under 10 ms per question, peak memory about 40 MB. Details are in `submission/H5_footprint.json`.

## 9. Run it yourself

**Data.** The organiser's data pack is not included. Extract it to `h5_data/H5_Frontline_Health_Worker_Companion/data/`.

**Android app** (JDK 17, Android SDK 34):

```bash
./gradlew :app:assembleDebug -PabiOnly=arm64-v8a -PlightVoice=true
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Full speech models (about 380 MB): `python tools/get_voice_models.py`.

**ANM Hub** (Python 3.11+, PostgreSQL 16):

```bash
pip install -r backend/requirements.txt
cp backend/.env.example backend/.env      # then fill in your own values
cd backend
python -m alembic upgrade head
python -X utf8 -m tools.provision_demo --org MANDAL-DEMO --asha ASHA-01 --anm ANM-01
python run_hub.py --host 0.0.0.0 --port 8443
```

The hub prints its certificate fingerprint; enter it in the phone with the enrolment code. The dashboard is at `https://<laptop-address>:8443/dashboard`. For generated answers, install Ollama and run `ollama pull qwen3:4b`.

**Tests**

```bash
cd backend && python -X utf8 -m pytest tests -q
cd h5 && python -X utf8 -m pytest tests -q
./gradlew :core:h5-engine:test :core:ai-runtime:test :core:p2p:test :app:testDebugUnitTest
python tools/h5_regression.py
```

## 10. Repository map

| Folder | Contents |
|---|---|
| `app/` | Android app: ASHA and ANM screens, voice, networking, shift packages |
| `core/h5-engine/` | Kotlin protocol engine |
| `core/p2p/` | Encryption, pairing, transport, hub client |
| `core/` (others) | Models, database, AI interfaces, localization, design system |
| `backend/` | ANM Hub: API, dashboard, migrations, tests |
| `h5/` | Python reference engine and submission generator |
| `submission/` | Answers, visit list and footprint files |
| `tools/` | Helper scripts |

## 11. Limitations

- The generative model runs only on the hub, not on the phone.
- Phones exchange data only while connected. There are no background push notifications.
- The alarm has not been verified on a locked phone or after a reboot.
- The phone-to-hub path was tested through a USB-debugging tunnel; a full test over a real hotspot is still pending.
- Protocols and data are simplified or synthetic and not for clinical use.
