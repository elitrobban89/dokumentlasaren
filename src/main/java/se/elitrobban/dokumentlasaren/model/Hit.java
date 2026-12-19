package se.elitrobban.dokumentlasaren.model;

/**
 * En träff i en sökning.
 *
 * @param rank       plats i listan, från 1
 * @param file       filnamnet
 * @param chunkIndex vilken bit av filen (bara vektorsökning, annars null)
 * @param score      textScore för fulltext, likhet 0–1 för vektor
 * @param snippet    början av texten på en rad
 * @param text       hela biten, eller början av dokumentet för fulltext
 */
public record Hit(int rank, String file, Integer chunkIndex, double score, String snippet,
                  String text) {}
