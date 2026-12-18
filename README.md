# Dokumentläsaren (webb)

Webbversionen av dokumentläsaren, som körs på [elitrobban.se/dokumentlasaren](https://elitrobban.se/dokumentlasaren/). Den läser in `.txt`, `.md` och `.pdf` och söker i dem på två sätt: fulltext (samma ord) och vektorer (samma betydelse). Redis sparar svaren i 10 minuter och räknar sökningar, HIT och MISS.

Appen bygger på grupparbetet [ithsjava26/grupp1-dokumentlasaren](https://github.com/ithsjava26/grupp1-dokumentlasaren), som är en kommandotolk. Det här repot är fristående och ändrar ingenting där.

## Skillnader mot grupparbetet

| Grupparbetet | Webben |
|---|---|
| Kommandotolk (`CliApp`) | Spring Boot med REST-API och en webbsida |
| Läser filer från en sökväg | Filerna laddas upp. Bara den som har `ADMIN_KEY` får ladda upp |
| Ollama med `bge-m3` lokalt | Voyage AI (`voyage-4`), också 1024 tal per vektor |
| Databasen `grupparbete`, collection `bilar` | Databasen `dokumentlasaren_webb`, collection `documents` |
| Redis lokalt i Docker | Redis i molnet. Alla nycklar börjar med `webb:` |
| Historiken är gemensam | Varje besökare har sin egen historik |

`Chunker` är oförändrad. Importen följer samma regler: SHA-256 på innehållet, inga dubbletter, nytt innehåll ersätter det gamla, och vektorerna räknas ut innan något sparas.

## API

| Anrop | Vad det gör |
|---|---|
| `GET /api/search?q=...&type=alla` | Söker. `type` är `text`, `vektor` eller `alla` |
| `GET /api/history` | Besökarens senaste frågor (headern `X-Visitor-Id`) |
| `GET /api/stats` | Frågor, HIT, MISS, antal dokument och bitar |
| `GET /api/documents` | Filerna som går att söka i |
| `GET /api/health` | 200 om Atlas och Redis svarar, annars 503 |
| `POST /api/admin/import` | Laddar upp filer (`files`, headern `X-Admin-Key`) |

Varje IP-adress får göra 30 sökningar i timmen (`SEARCH_RATE_LIMIT`), eftersom varje vektorsökning kostar ett anrop till Voyage AI.

## Miljövariabler

| Variabel | Krävs | Standard |
|---|---|---|
| `MONGO_URI` | ja | |
| `MONGO_DATABASE` | nej | `dokumentlasaren_webb` |
| `REDIS_URL` | ja, på Render | `redis://localhost:6379` |
| `VOYAGE_API_KEY` | ja, för vektorsökning och import | |
| `VOYAGE_MODEL` | nej | `voyage-4` |
| `ADMIN_KEY` | ja, för uppladdning | uppladdningen är avstängd |
| `SEARCH_RATE_LIMIT` | nej | `30` |
| `CORS_ALLOWED_ORIGINS` | nej | `https://elitrobban.se,http://localhost:8080` |

Text-indexet och vektorindexet skapas när appen startar, om de inte redan finns. Atlas behöver någon minut innan vektorindexet går att söka i.

## Köra lokalt

```powershell
docker start redis
$env:VOYAGE_API_KEY = "..."; $env:ADMIN_KEY = "..."
.\mvnw.cmd spring-boot:run
```

Öppna sedan http://localhost:8080. `MONGO_URI` läses från miljön, som i grupparbetet.

## Render

`render.yaml` är en Blueprint som skapar webbtjänsten `dokumentlasaren` (Docker) och en Redis, `dokumentlasaren-redis`, i Frankfurt. `REDIS_URL` kopplas automatiskt. `MONGO_URI`, `VOYAGE_API_KEY` och `ADMIN_KEY` fylls i när Blueprinten skapas. Atlas måste släppa in Render under Network Access.

## Webbsidan på elitrobban.se

Klistra in `wordpress-snippet.html` i ett block av typen Anpassad HTML. Snippeten innehåller bara markup och stil. Koden laddas från `dokumentlasaren.js` på Render, så en ändring i den syns direkt utan att något behöver klistras in igen.

Besökarna kan bara söka och se vilka filer som finns. Uppladdningen ligger på adminsidan `https://dokumentlasaren.onrender.com/admin.html` och kräver `ADMIN_KEY`. Filerna sparas aldrig som filer: bara texten tas ut (PDF med PDFBox) och sparas i Atlas, så inget som laddas upp kan köras.

Får Voyage AI för många anrop (429) eller ett tillfälligt serverfel försöker importen igen upp till fyra gånger och väntar högst 20 sekunder. En sökning försöker en gång till och väntar högst 3 sekunder.
