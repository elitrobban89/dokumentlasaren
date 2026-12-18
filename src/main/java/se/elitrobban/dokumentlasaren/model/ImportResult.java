package se.elitrobban.dokumentlasaren.model;

/**
 * Vad som hände med en uppladdad fil. Samma utfall som utskrifterna i grupparbetets
 * DocumentImporter, men som data som webbsidan kan visa.
 */
public record ImportResult(String fileName, Status status, int chunks, String message) {

    public enum Status {
        SPARAD,      // Ny fil
        UPPDATERAD,  // Samma filnamn, nytt innehåll
        OFORANDRAD,  // Samma filnamn och samma innehåll
        DUBBLETT,    // Samma innehåll finns redan under ett annat filnamn
        TOM,         // Ingen text, t.ex. en PDF med bara bilder
        STODS_INTE,  // Inte .txt, .md eller .pdf
        FEL          // Gick inte att läsa eller spara
    }

    public static ImportResult of(String fileName, Status status, String message) {
        return new ImportResult(fileName, status, 0, message);
    }

    /** Sant om databasen ändrades, så att gamla sökresultat i cachen kan vara fel. */
    public boolean changedData() {
        return status == Status.SPARAD || status == Status.UPPDATERAD;
    }
}
