package fr.tilleuls.mediatheque.emprunt;

import fr.tilleuls.mediatheque.model.Adherent;
import fr.tilleuls.mediatheque.model.Categorie;
import fr.tilleuls.mediatheque.model.Document;
import fr.tilleuls.mediatheque.model.Emprunt;
import fr.tilleuls.mediatheque.model.TypeDocument;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EmpruntRepositoryEnMemoireTest {

    private static final LocalDate DATE_EMPRUNT = LocalDate.of(2026, 3, 1);
    private static final LocalDate DATE_RETOUR = LocalDate.of(2026, 3, 22);

    private final EmpruntRepositoryEnMemoire repository = new EmpruntRepositoryEnMemoire();

    private Emprunt empruntPour(Adherent adherent, String codeDocument) {
        Document document = new Document(codeDocument, "Titre " + codeDocument, TypeDocument.LIVRE);
        return new Emprunt(adherent, document, DATE_EMPRUNT, DATE_RETOUR);
    }

    @Test
    void nombre_emprunts_en_cours_filtre_uniquement_les_emprunts_de_l_adherent() {
        Adherent jeanne = new Adherent("A-0001", "Jeanne Martin", Categorie.ADULTE);
        Adherent paul = new Adherent("A-0002", "Paul Durand", Categorie.ADULTE);

        repository.enregistrer(empruntPour(jeanne, "D-0001"));
        repository.enregistrer(empruntPour(jeanne, "D-0002"));
        repository.enregistrer(empruntPour(paul, "D-0003"));

        assertEquals(2, repository.nombreEmpruntsEnCours("A-0001"));
        assertEquals(1, repository.nombreEmpruntsEnCours("A-0002"));
        assertEquals(0, repository.nombreEmpruntsEnCours("A-9999"));
    }
}