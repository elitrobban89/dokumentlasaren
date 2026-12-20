# Dokumentläsaren

[![CI](https://github.com/elitrobban89/dokumentlasaren/actions/workflows/ci.yml/badge.svg)](https://github.com/elitrobban89/dokumentlasaren/actions/workflows/ci.yml)

En sökmotor för dokument som söker på två sätt samtidigt: på **orden** du skriver (fulltext) och på **vad du menar** (vektorer). Ställ en fråga, så skriver en AI ett utförligt svar med källor ur dokumenten, och under det ser du båda sökningarna sida vid sida.

**Prova den:** [elitrobban.se/dokumentlasaren](https://elitrobban.se/dokumentlasaren/)

Dokumentläsaren är också ett **grupparbete** på ITHS: [ithsjava26/grupp1-dokumentlasaren](https://github.com/ithsjava26/grupp1-dokumentlasaren), en kommandotolk i Java. Det här repot är min egen webbversion av den, se [Bakgrund](#bakgrund).

![Dokumentläsaren: sökfältet, två resultatkort och statistiken](docs/skarmbild.png)

## Två sätt att söka

Frågan *"vilken bil passar en stor familj"* mot demodatan (bilbeskrivningar):

| | Samma ord (fulltext) | Samma betydelse (vektorer) |
|---|---|---|
| **Hur** | MongoDB:s text-index, rangordnat efter `textScore` | Frågan blir en vektor hos Voyage AI, och `$vectorSearch` i Atlas hittar de närmaste bitarna |
| **Etta** | `volvo-240.pdf` (poäng 2,29) | `volvo-v70.md` (likhet 0,741) |
| **Hittar** | Dokument som innehåller orden *bil*, *stor* och *familj* | Familjebilar, även där orden inte står i texten: Volvo V70, Kia Niro, Volvo XC60 |

Svaret sparas i Redis i 10 minuter. Samma fråga igen svarar direkt från cachen, utan att Atlas eller Voyage AI behöver frågas, och sidan visar hur länge svaret ligger kvar.

## AI-svaret

Under sökrutan står ett svar på själva frågan, skrivet av en språkmodell hos Groq. Metoden kallas RAG (*retrieval-augmented generation*):

1. De fem bästa bitarna från vektorsökningen, plus högst två dokument som bara fulltextsökningen hittade, skickas med frågan till modellen.
2. Modellen får bara använda det som står där, och skriver källans nummer efter varje påstående. Svarar dokumenten inte på frågan ska den säga det.
3. Sidan visar svaret med källorna under. Badgen *Groq AI svarar* överst syns när servern har en nyckel till Groq. Det är ett eget anrop, så sökresultaten visas direkt och svaret fylls på efter någon sekund.

Svaret sparas i Redis i ett dygn, eftersom Groqs gratisnivå ger 100 anrop per dygn och modell, delat av kontots alla appar. Av samma skäl finns ett dagstak på 50 nya svar (`ANSWER_DAILY_LIMIT`). Är den första modellen full provas nästa, och utan svar från Groq fungerar sökningen som vanligt. AI kan göra fel, så sidan ber läsaren kontrollera viktiga uppgifter i källorna.

## Så hänger det ihop

```mermaid
flowchart LR
    W["elitrobban.se<br/>WordPress-snippet"] -- "dokumentlasaren.js<br/>REST-API" --> S["Spring Boot<br/>på Render"]
    S -- "cache, historik,<br/>statistik, tak" --> R[("Redis")]
    S -- "text-index och<br/>$vectorSearch" --> M[("MongoDB Atlas")]
    S -- "frågan och bitarna<br/>blir vektorer" --> V["Voyage AI"]
    S -- "frågan och bästa bitarna<br/>blir ett svar" --> G["Groq"]
```

**Import** (bara admin): filen läses (PDF med PDFBox) → SHA-256 på texten avgör om den är ny, ändrad, oförändrad eller en dubblett → texten delas i bitar på hela meningar med överlapp → Voyage AI gör en vektor med 1 024 tal per bit → dokumentet och bitarna sparas i Atlas → cachen töms.

**Sökning:** frågan räknas och sparas i besökarens historik → Redis svarar om svaret redan finns (HIT) → annars körs fulltext mot `documents` och vektorsökning mot `chunks` (MISS), och svaret sparas i Redis.

## Teknik

| Del | Används till |
|---|---|
| Java 27, Spring Boot 4.2.1 | REST-API och de statiska sidorna |
| MongoDB Atlas (drivrutinen direkt) | Dokument, bitar, text-index och vektorindex |
| Voyage AI (`voyage-4`) | Embeddings, 1 024 tal per vektor |
| Groq (`qwen/qwen3.8-27b`, reserv `openai/gpt-oss-120b`) | AI-svaret |
| Redis (Jedis 8.1) | Cache, besökarnas historik, statistik och tak för antal sökningar |
| PDFBox | Texten ur PDF-filer |
| Render | Docker-tjänst och Key Value, Blueprint i `render.yaml`. Key Value kör Valkey, den fria versionen av Redis, med samma kommandon |
| GitHub Actions | Bygge och 48 tester vid varje push |

## Data

| Var | Vad |
|---|---|
| Atlas `documents` | `fileName`, `content`, `sha256`, `importedAt`. Text-index på `fileName` och `content` (svenska) |
| Atlas `chunks` | `documentId`, `chunkIndex`, `text`, `embedding`. Vektorindexet `vector_index` (1 024 tal, cosinus) |
| Redis `webb:cache:<typ>:<fråga>` | Sökresultatet som JSON, 10 minuter |
| Redis `webb:cache:svar:<fråga>` | AI-svaret som JSON, ett dygn. Töms vid import, som resten av cachen |
| Redis `webb:history:<besökar-id>` | Besökarens 10 senaste frågor, en vecka |
| Redis `webb:stats:*` | Antal frågor, HIT och MISS |
| Redis `webb:ratelimit:<ip>:<timme>` | Antal sökningar per IP-adress, en timme |
| Redis `webb:ratelimit:svar:*` | Antal AI-svar per IP-adress och timme, och för alla per dygn |

Indexen skapas när appen startar, om de inte redan finns. Atlas behöver någon minut innan ett nytt vektorindex går att söka i.

## Säkerhet

- **Besökarna kan bara söka** och se vilka filer som finns. Uppladdningen finns på `/admin.html` och kräver `ADMIN_KEY`, som jämförs i konstant tid. Saknas nyckeln är uppladdningen avstängd.
- **Inget som laddas upp kan köras.** Filerna sparas aldrig som filer: bara texten tas ut och sparas i Atlas. Bara `.txt`, `.md` och `.pdf`, högst 10 MB per fil och 20 filer åt gången.
- **Tak på sökningar:** 30 per IP-adress och timme, eftersom varje vektorsökning kostar ett anrop till Voyage AI. AI-svaren har samma tak med en egen räknare. IP-adressen läses från `CF-Connecting-IP`, som inte går att förfalska bakom Cloudflare.
- **Sidan skriver aldrig ut filinnehåll som HTML** (bara `textContent`), och historiken är besökarens egen, så ingen ser vad andra har sökt på.
- **Frågan skickas till Voyage AI och Groq**, tillsammans med bitarna ur dokumenten. Skriv därför inga personuppgifter i sökrutan.
- **Omförsök:** svarar Voyage AI 429 eller med ett tillfälligt serverfel försöker importen igen upp till fyra gånger (högst 20 s väntan) och en sökning en gång till (högst 3 s).

## API

| Anrop | Vad det gör |
|---|---|
| `GET /api/search?q=...&type=alla` | Söker. `type` är `text`, `vektor` eller `alla` |
| `GET /api/answer?q=...` | AI-svaret med källor. `available` är `false` om `GROQ_API_KEY` saknas |
| `GET /api/history` | Besökarens senaste frågor (headern `X-Visitor-Id`) |
| `GET /api/stats` | Frågor, HIT, MISS, antal dokument och bitar |
| `GET /api/documents` | Filerna som går att söka i |
| `GET /api/system` | Versionerna som kör just nu (Java, Spring Boot, MongoDB, Redis/Valkey) och antal dokument och bitar |
| `GET /api/health` | 200 om Atlas och Redis svarar, annars 503 |
| `POST /api/admin/import` | Laddar upp filer (`files`, headern `X-Admin-Key`) |

## Köra lokalt

Kräver Java 27, Docker (för Redis) och en `MONGO_URI` till Atlas.

```powershell
docker start redis
$env:VOYAGE_API_KEY = "..."; $env:ADMIN_KEY = "..."
.\mvnw.cmd spring-boot:run
```

Öppna http://localhost:8080 för sökningen och http://localhost:8080/admin.html för uppladdningen. Testfiler finns i `testdata/bilar`. Lokalt används samma Redis som grupparbetet, men alla nycklar börjar med `webb:`, så de krockar inte.

```powershell
.\mvnw.cmd verify   # bygger och kör de 48 testerna
```

### Miljövariabler

| Variabel | Krävs | Standard |
|---|---|---|
| `MONGO_URI` | ja | |
| `MONGO_DATABASE` | nej | `dokumentlasaren_webb` |
| `REDIS_URL` | ja, på Render | `redis://localhost:6379` |
| `VOYAGE_API_KEY` | ja, för vektorsökning och import | |
| `VOYAGE_MODEL` | nej | `voyage-4` |
| `GROQ_API_KEY` | ja, för AI-svaret | sidan visar bara sökresultaten |
| `GROQ_MODELS` | nej | `qwen/qwen3.8-27b,openai/gpt-oss-120b`, provas i ordning |
| `ANSWER_DAILY_LIMIT` | nej | `50` |
| `ADMIN_KEY` | ja, för uppladdning | uppladdningen är avstängd |
| `SEARCH_RATE_LIMIT` | nej | `30` |
| `CORS_ALLOWED_ORIGINS` | nej | `https://elitrobban.se,http://localhost:8080` |

Specialtecken i lösenordet i `MONGO_URI` måste vara URL-kodade (`%` blir `%25`, `@` blir `%40`). Annars stoppar appen vid start med ett tydligt fel.

## Driftsättning

1. **Render:** skapa en Blueprint från repot. `render.yaml` skapar webbtjänsten `dokumentlasaren` (Docker) och Redis-tjänsten `dokumentlasaren-redis` i Frankfurt, och kopplar `REDIS_URL`. Lägg in `MONGO_URI`, `VOYAGE_API_KEY`, `GROQ_API_KEY` och `ADMIN_KEY` under **Environment**.
2. **Atlas:** släpp in Render under **Network Access**.
3. **Voyage AI:** lägg in en betalmetod. Utan den tillåts bara 3 anrop per minut.
4. **WordPress:** klistra in `wordpress-snippet.html` i ett block av typen Anpassad HTML. Snippeten innehåller markup och stil, och koden laddas från `dokumentlasaren.js` på Render. Ändringar i JS-filen och uppstartsskärmen (`splash.js`, visa igen med `?splash=1`) syns direkt, men ändras markupen måste snippeten klistras in igen.
5. **Innehåll:** ladda upp filerna på `/admin.html`.

Tjänsten ligger på Renders gratisnivå och somnar efter en stunds tystnad. Med Javas startcache (`app.aot`, inspelad när imagen byggs) vaknar den på 17 sekunder i stället för 62, uppmätt lokalt med samma resurser (0,1 processorkärna). WordPress-sidan hämtar uppstartsskärmen från CarAdvice, som alltid är vaken, så att den syns medan tjänsten vaknar. Den ligger kvar tills sidan är ifylld och går att använda, högst 90 sekunder (`APP.vanta` och `APP.redo`), och skriptet står först i snippeten så att sidan inte hinner visas före skärmen (2026-12-20). Filen där (`dokumentlasaren-splash.js`) är en kopia av `splash.js`: ändras den ena ska den andra kopieras om, och splash-vakten i CarAdvice säger till om de skiljer sig.

## Projektstruktur

```
src/main/java/se/elitrobban/dokumentlasaren/
├── config/    MongoConfig (anslutning och index), RedisConfig, WebConfig (CORS), ClientIp
├── service/   Chunker, DocumentImporter, EmbeddingService (Voyage AI), SearchService (sökning och Redis), AnswerService och GroqService (AI-svaret)
├── web/       SearchController, AnswerController, AdminController, SystemController, ApiExceptionHandler
└── model/     Hit, SearchResponse, AnswerResponse, ImportResult
src/main/resources/static/
├── dokumentlasaren.js   koden för sidan, delas av alla sidor
├── splash.js            uppstartsskärmen, visas varje gång sidan laddas
├── index.html           testsidan på Render
└── admin.html           sökningen plus uppladdningen
wordpress-snippet.html   klistras in på elitrobban.se
render.yaml              Render Blueprint
```

## Bakgrund

Dokumentläsaren började som ett grupparbete i Javakursen på ITHS: [ithsjava26/grupp1-dokumentlasaren](https://github.com/ithsjava26/grupp1-dokumentlasaren), en kommandotolk som körs på den egna datorn. Det här repot är webbversionen och påverkar inte grupparbetet.

| Grupparbetet | Webbversionen |
|---|---|
| Kommandotolk (`CliApp`) | Spring Boot med REST-API och en webbsida |
| Läser filer från en sökväg | Filerna laddas upp på adminsidan |
| Ollama med `bge-m3` på den egna datorn | Voyage AI (`voyage-4`), också 1 024 tal per vektor |
| Databasen `grupparbete`, collection `bilar` | Databasen `dokumentlasaren_webb`, collection `documents` |
| Redis lokalt i Docker | Redis på Render, nycklar med prefixet `webb:` |
| En gemensam historik | Varje besökare har sin egen historik |

`Chunker` är oförändrad från grupparbetet, och importen följer samma regler: SHA-256 på innehållet, inga dubbletter, nytt innehåll ersätter det gamla, och vektorerna räknas ut innan något sparas.
