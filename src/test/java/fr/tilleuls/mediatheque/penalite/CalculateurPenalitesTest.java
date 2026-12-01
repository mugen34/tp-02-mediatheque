package fr.tilleuls.mediatheque.penalite;

import fr.tilleuls.mediatheque.model.Adherent;
import fr.tilleuls.mediatheque.model.Categorie;
import fr.tilleuls.mediatheque.model.Document;
import fr.tilleuls.mediatheque.model.Emprunt;
import fr.tilleuls.mediatheque.model.TypeDocument;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CalculateurPenalitesTest {

    private static final LocalDate RETOUR_PREVU = LocalDate.of(2026, 3, 10);

    private final GrilleTarifaire grille = new GrilleTarifaire(
            Map.of(TypeDocument.LIVRE, new BigDecimal("0.20"),
                   TypeDocument.DVD, new BigDecimal("0.50")),
            new BigDecimal("5.00"),
            3);

    private final CalculateurPenalites calculateur = new CalculateurPenalites(grille);

    private final Adherent adulte = new Adherent("A-0042", "Jeanne Martin", Categorie.ADULTE);

    private Emprunt empruntDe(TypeDocument type) {
        Document document = new Document("D-0001", "Un document", type);
        return new Emprunt(adulte, document, RETOUR_PREVU.minusDays(type.dureeEmpruntJours()), RETOUR_PREVU);
    }

    // --- Tests existants ---

    @Test
    void pas_de_penalite_si_le_document_est_rendu_a_temps() {
        assertEquals(new BigDecimal("0.00"), calculateur.calculer(empruntDe(TypeDocument.LIVRE), RETOUR_PREVU));
    }

    @Test
    void pas_de_penalite_si_le_document_est_rendu_en_avance() {
        assertEquals(new BigDecimal("0.00"),
                calculateur.calculer(empruntDe(TypeDocument.LIVRE), RETOUR_PREVU.minusDays(4)));
    }

    @Test
    void un_retard_au_dela_de_la_tolerance_est_facture() {
        BigDecimal montant = calculateur.calculer(empruntDe(TypeDocument.LIVRE), RETOUR_PREVU.plusDays(6));

        assertTrue(montant.signum() > 0);
    }

    @Test
    void un_enfant_ne_paie_jamais_de_penalite() {
        Adherent enfant = new Adherent("E-0007", "Léo Martin", Categorie.ENFANT);
        Document livre = new Document("L-0001", "Le Petit Prince", TypeDocument.LIVRE);
        Emprunt emprunt = new Emprunt(enfant, livre, RETOUR_PREVU.minusDays(21), RETOUR_PREVU);

        assertEquals(new BigDecimal("0.00"), calculateur.calculer(emprunt, RETOUR_PREVU.plusDays(20)));
    }

    @Test
    void la_penalite_est_plafonnee() {
        assertEquals(new BigDecimal("5.00"),
                calculateur.calculer(empruntDe(TypeDocument.DVD), RETOUR_PREVU.plusDays(60)));
    }

    // --- Nouveaux tests ajoutés ---

    @Test
    void cas_client_martine_lefevre_trois_jours_de_retard_dans_la_tolerance() {
        Adherent martine = new Adherent("A-1187", "Martine Lefèvre", Categorie.ADULTE);
        Document petitPrince = new Document("L-0001", "Le Petit Prince", TypeDocument.LIVRE);
        LocalDate retourPrevu = LocalDate.of(2026, 10, 13);
        LocalDate retourEffectif = LocalDate.of(2026, 10, 16);
        Emprunt emprunt = new Emprunt(
                martine,
                petitPrince,
                retourPrevu.minusDays(TypeDocument.LIVRE.dureeEmpruntJours()),
                retourPrevu);

        assertEquals(new BigDecimal("0.00"), calculateur.calculer(emprunt, retourEffectif));
    }

    @Test
    void un_retard_de_cinq_jours_sur_un_livre_facture_deux_jours() {
        // 5 jours de retard - 3 jours de tolérance = 2 jours facturés * 0,20 € = 0,40 €
        assertEquals(new BigDecimal("0.40"),
                calculateur.calculer(empruntDe(TypeDocument.LIVRE), RETOUR_PREVU.plusDays(5)));
    }

    @Test
    void un_retard_de_cinq_jours_sur_un_dvd_applique_le_tarif_dvd() {
        // 5 jours de retard - 3 jours de tolérance = 2 jours facturés * 0,50 € = 1,00 €
        assertEquals(new BigDecimal("1.00"),
                calculateur.calculer(empruntDe(TypeDocument.DVD), RETOUR_PREVU.plusDays(5)));
    }

    @Test
    void jours_de_retard_compte_exactement_les_jours_ecoules() {
        Emprunt emprunt = empruntDe(TypeDocument.LIVRE);

        assertEquals(-1, CalculateurPenalites.joursDeRetard(emprunt, RETOUR_PREVU.minusDays(1)));
        assertEquals(0, CalculateurPenalites.joursDeRetard(emprunt, RETOUR_PREVU));
        assertEquals(3, CalculateurPenalites.joursDeRetard(emprunt, RETOUR_PREVU.plusDays(3)));
        assertEquals(5, CalculateurPenalites.joursDeRetard(emprunt, RETOUR_PREVU.plusDays(5)));
    }

    @Test
    void la_penalite_est_arrondie_a_deux_decimales_half_up() {
        GrilleTarifaire grilleArrondi = new GrilleTarifaire(
                Map.of(TypeDocument.LIVRE, new BigDecimal("0.335")),
                new BigDecimal("10.00"),
                0);
        CalculateurPenalites calcArrondi = new CalculateurPenalites(grilleArrondi);

        // 1 jour de retard avec tolérance 0 -> 1 * 0,335 = 0,335 -> 0,34 €
        assertEquals(new BigDecimal("0.34"),
                calcArrondi.calculer(empruntDe(TypeDocument.LIVRE), RETOUR_PREVU.plusDays(1)));
    }
}