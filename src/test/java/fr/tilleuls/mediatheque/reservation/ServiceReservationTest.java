package fr.tilleuls.mediatheque.reservation;

import fr.tilleuls.mediatheque.emprunt.EmpruntRepository;
import fr.tilleuls.mediatheque.emprunt.EmpruntRepositoryEnMemoire;
import fr.tilleuls.mediatheque.model.Adherent;
import fr.tilleuls.mediatheque.model.Categorie;
import fr.tilleuls.mediatheque.model.Document;
import fr.tilleuls.mediatheque.model.Emprunt;
import fr.tilleuls.mediatheque.model.Reservation;
import fr.tilleuls.mediatheque.model.StatutReservation;
import fr.tilleuls.mediatheque.model.TypeDocument;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServiceReservationTest {

    private static class HorlogeFixe extends Clock {
        private LocalDate date;

        HorlogeFixe(LocalDate dateInitiale) {
            this.date = dateInitiale;
        }

        void fixerDate(LocalDate nouvelleDate) {
            this.date = nouvelleDate;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return date.atStartOfDay(ZoneOffset.UTC).toInstant();
        }
    }

    private HorlogeFixe horloge;
    private EmpruntRepository empruntRepository;
    private ReservationRepository reservationRepository;
    private ServiceReservation service;

    private final Adherent mmeDupont = new Adherent("A-0001", "Claire Dupont", Categorie.ADULTE);
    private final Adherent mPetit = new Adherent("A-0002", "Paul Petit", Categorie.ADULTE);
    private final Adherent mmeLeroy = new Adherent("A-0003", "Sophie Leroy", Categorie.ADULTE);
    private final Adherent enfant = new Adherent("E-0001", "Léo Martin", Categorie.ENFANT);

    private final Document lesMiserables = new Document("L-0001", "Les Misérables", TypeDocument.LIVRE);
    private final Document dune = new Document("L-0002", "Dune", TypeDocument.LIVRE);
    private final Document inception = new Document("D-0001", "Inception", TypeDocument.DVD);
    private final Document tintin = new Document("B-0001", "Tintin au Tibet", TypeDocument.LIVRE);

    @BeforeEach
    void setUp() {
        horloge = new HorlogeFixe(LocalDate.of(2026, 11, 10));
        empruntRepository = new EmpruntRepositoryEnMemoire();
        reservationRepository = new ReservationRepositoryEnMemoire();
        service = new ServiceReservation(reservationRepository, empruntRepository, horloge);
    }

    private void emprunter(Adherent emprunteur, Document document, LocalDate dateEmprunt) {
        empruntRepository.enregistrer(
                new Emprunt(emprunteur, document, dateEmprunt, dateEmprunt.plusDays(document.type().dureeEmpruntJours()))
        );
    }

    @Nested
    @DisplayName("US 1 - Réserver un document (R1 à R4)")
    class ReserverDocumentTests {

        @Test
        @DisplayName("R1 & R4 : Accepte la réservation d'un document emprunté avec le statut EN_ATTENTE")
        void accepte_reservation_si_document_emprunte() {
            LocalDate dateReservation = LocalDate.of(2026, 11, 10);
            horloge.fixerDate(dateReservation);
            emprunter(mmeDupont, lesMiserables, LocalDate.of(2026, 11, 1));

            Reservation reservation = service.reserver(mPetit, lesMiserables);

            assertEquals(mPetit, reservation.adherent());
            assertEquals(lesMiserables, reservation.document());
            assertEquals(dateReservation, reservation.dateReservation());
            assertEquals(StatutReservation.EN_ATTENTE, reservation.statut());
            assertNull(reservation.dateLimiteRetrait());
        }

        @Test
        @DisplayName("R1 & R4 : Refuse avec un message explicatif si le document est disponible en rayon")
        void refuse_reservation_si_document_non_emprunte() {
            horloge.fixerDate(LocalDate.of(2026, 11, 10));

            ReservationRefuseeException exception = assertThrows(ReservationRefuseeException.class,
                    () -> service.reserver(mPetit, lesMiserables));

            assertNotNull(exception.getMessage());
            assertFalse(exception.getMessage().isBlank());
        }

        @Test
        @DisplayName("R2 : Refuse si l'adhérent a déjà une réservation EN_ATTENTE sur le même document")
        void refuse_doublon_reservation_en_attente() {
            emprunter(mmeDupont, lesMiserables, LocalDate.of(2026, 11, 1));
            horloge.fixerDate(LocalDate.of(2026, 11, 10));
            service.reserver(mPetit, lesMiserables);

            horloge.fixerDate(LocalDate.of(2026, 11, 11));
            ReservationRefuseeException exception = assertThrows(ReservationRefuseeException.class,
                    () -> service.reserver(mPetit, lesMiserables));

            assertNotNull(exception.getMessage());
            assertFalse(exception.getMessage().isBlank());
        }

        @Test
        @DisplayName("R2 : Refuse si l'adhérent a déjà une réservation DISPONIBLE sur le même document")
        void refuse_doublon_reservation_disponible() {
            emprunter(mmeDupont, lesMiserables, LocalDate.of(2026, 11, 1));
            horloge.fixerDate(LocalDate.of(2026, 11, 10));
            service.reserver(mPetit, lesMiserables);
            horloge.fixerDate(LocalDate.of(2026, 11, 16));
            service.documentRendu(lesMiserables);

            horloge.fixerDate(LocalDate.of(2026, 11, 17));
            ReservationRefuseeException exception = assertThrows(ReservationRefuseeException.class,
                    () -> service.reserver(mPetit, lesMiserables));

            assertNotNull(exception.getMessage());
            assertFalse(exception.getMessage().isBlank());
        }

        @Test
        @DisplayName("R2 : Autorise une nouvelle réservation sur le même document si la précédente est EXPIREE")
        void autorise_reservation_apres_expiration_sur_meme_document() {
            emprunter(mmeDupont, lesMiserables, LocalDate.of(2026, 11, 1));
            horloge.fixerDate(LocalDate.of(2026, 11, 10));
            service.reserver(mPetit, lesMiserables);
            horloge.fixerDate(LocalDate.of(2026, 11, 16)); // limite 19/11
            service.documentRendu(lesMiserables);
            horloge.fixerDate(LocalDate.of(2026, 11, 20)); // expire le 20/11
            service.expirerReservations();

            horloge.fixerDate(LocalDate.of(2026, 11, 21));
            Reservation nouvelle = service.reserver(mPetit, lesMiserables);

            assertEquals(StatutReservation.EN_ATTENTE, nouvelle.statut());
        }

        @Test
        @DisplayName("R3 : Un adulte peut avoir au maximum 3 réservations en cours")
        void limite_adulte_a_trois_reservations_en_cours() {
            LocalDate dateEmprunt = LocalDate.of(2026, 11, 1);
            horloge.fixerDate(LocalDate.of(2026, 11, 10));
            emprunter(mmeDupont, lesMiserables, dateEmprunt);
            emprunter(mmeDupont, dune, dateEmprunt);
            emprunter(mmeDupont, inception, dateEmprunt);
            emprunter(mmeDupont, tintin, dateEmprunt);

            service.reserver(mPetit, lesMiserables);
            service.reserver(mPetit, dune);
            service.reserver(mPetit, inception);

            ReservationRefuseeException exception = assertThrows(ReservationRefuseeException.class,
                    () -> service.reserver(mPetit, tintin));

            assertNotNull(exception.getMessage());
            assertFalse(exception.getMessage().isBlank());
        }

        @Test
        @DisplayName("R3 : Un enfant peut avoir au maximum 1 réservation en cours")
        void limite_enfant_a_une_reservation_en_cours() {
            LocalDate dateEmprunt = LocalDate.of(2026, 11, 1);
            horloge.fixerDate(LocalDate.of(2026, 11, 10));
            emprunter(mmeDupont, lesMiserables, dateEmprunt);
            emprunter(mmeDupont, dune, dateEmprunt);

            service.reserver(enfant, lesMiserables);

            ReservationRefuseeException exception = assertThrows(ReservationRefuseeException.class,
                    () -> service.reserver(enfant, dune));

            assertNotNull(exception.getMessage());
            assertFalse(exception.getMessage().isBlank());
        }

        @Test
        @DisplayName("R3 : Une réservation EXPIREE ne compte plus dans le plafond de l'adhérent")
        void reservation_expiree_libere_le_quota() {
            LocalDate dateEmprunt = LocalDate.of(2026, 11, 1);
            emprunter(mmeDupont, lesMiserables, dateEmprunt);
            emprunter(mmeDupont, dune, dateEmprunt);

            horloge.fixerDate(LocalDate.of(2026, 11, 10));
            service.reserver(enfant, lesMiserables);
            horloge.fixerDate(LocalDate.of(2026, 11, 16)); // limite 19/11
            service.documentRendu(lesMiserables);
            horloge.fixerDate(LocalDate.of(2026, 11, 20)); // expire
            service.expirerReservations();

            horloge.fixerDate(LocalDate.of(2026, 11, 21));
            Reservation nouvelle = service.reserver(enfant, dune);

            assertEquals(StatutReservation.EN_ATTENTE, nouvelle.statut());
        }
    }

    @Nested
    @DisplayName("US 2 - Mettre le document de côté au retour (R4 à R7)")
    class RetourDocumentTests {

        @Test
        @DisplayName("R4 & R5 : Passe uniquement la plus ancienne réservation EN_ATTENTE à DISPONIBLE")
        void met_a_disposition_la_plus_ancienne_reservation() {
            emprunter(mmeDupont, lesMiserables, LocalDate.of(2026, 11, 1));
            horloge.fixerDate(LocalDate.of(2026, 11, 10));
            Reservation premiere = service.reserver(mPetit, lesMiserables);
            horloge.fixerDate(LocalDate.of(2026, 11, 12));
            Reservation deuxieme = service.reserver(mmeLeroy, lesMiserables);

            horloge.fixerDate(LocalDate.of(2026, 11, 16));
            Optional<Reservation> miseADisposition = service.documentRendu(lesMiserables);

            assertTrue(miseADisposition.isPresent());
            assertEquals(premiere, miseADisposition.get());
            assertEquals(StatutReservation.DISPONIBLE, premiere.statut());
            assertEquals(StatutReservation.EN_ATTENTE, deuxieme.statut());
            assertNull(deuxieme.dateLimiteRetrait());
        }

        @Test
        @DisplayName("R6 : Calcule la date limite à retour + 3 jours sur un jour ouvré")
        void date_limite_retour_plus_trois_jours_ouvrables() {
            emprunter(mmeDupont, lesMiserables, LocalDate.of(2026, 11, 1));
            horloge.fixerDate(LocalDate.of(2026, 11, 10));
            Reservation reservation = service.reserver(mPetit, lesMiserables);

            // Retour lundi 16/11 + 3 jours = jeudi 19/11
            horloge.fixerDate(LocalDate.of(2026, 11, 16));
            service.documentRendu(lesMiserables);

            assertEquals(LocalDate.of(2026, 11, 19), reservation.dateLimiteRetrait());
        }

        @Test
        @DisplayName("R6 : Reporte la date limite au mardi suivant si retour + 3 jours tombe un dimanche")
        void reporte_date_limite_au_mardi_si_dimanche() {
            emprunter(mmeDupont, lesMiserables, LocalDate.of(2026, 11, 1));
            horloge.fixerDate(LocalDate.of(2026, 11, 10));
            Reservation reservation = service.reserver(mPetit, lesMiserables);

            // Retour jeudi 19/11 + 3 jours = dimanche 22/11 -> reporté au mardi 24/11
            horloge.fixerDate(LocalDate.of(2026, 11, 19));
            service.documentRendu(lesMiserables);

            assertEquals(LocalDate.of(2026, 11, 24), reservation.dateLimiteRetrait());
        }

        @Test
        @DisplayName("R6 : Reporte la date limite au mardi suivant si retour + 3 jours tombe un lundi")
        void reporte_date_limite_au_mardi_si_lundi() {
            emprunter(mmeDupont, lesMiserables, LocalDate.of(2026, 11, 1));
            horloge.fixerDate(LocalDate.of(2026, 11, 10));
            Reservation reservation = service.reserver(mPetit, lesMiserables);

            // Retour vendredi 20/11 + 3 jours = lundi 23/11 -> reporté au mardi 24/11
            horloge.fixerDate(LocalDate.of(2026, 11, 20));
            service.documentRendu(lesMiserables);

            assertEquals(LocalDate.of(2026, 11, 24), reservation.dateLimiteRetrait());
        }

        @Test
        @DisplayName("R7 : Ne fait rien si aucune réservation n'est en attente au retour")
        void aucune_action_si_aucune_reservation_en_attente() {
            emprunter(mmeDupont, lesMiserables, LocalDate.of(2026, 11, 1));
            emprunter(mmeDupont, dune, LocalDate.of(2026, 11, 1));
            horloge.fixerDate(LocalDate.of(2026, 11, 10));
            Reservation autreDoc = service.reserver(mPetit, dune);

            horloge.fixerDate(LocalDate.of(2026, 11, 16));
            Optional<Reservation> resultat = service.documentRendu(lesMiserables);

            assertTrue(resultat.isEmpty());
            assertEquals(StatutReservation.EN_ATTENTE, autreDoc.statut());
            assertNull(autreDoc.dateLimiteRetrait());
        }
    }

    @Nested
    @DisplayName("US 3 - Libérer les réservations non retirées (R8 et R9)")
    class ExpirationReservationsTests {

        @Test
        @DisplayName("R8 : La réservation reste DISPONIBLE jusqu'à la date limite incluse et expire le lendemain")
        void valide_jusqua_date_limite_incluse_puis_expire_le_lendemain() {
            emprunter(mmeDupont, lesMiserables, LocalDate.of(2026, 11, 1));
            horloge.fixerDate(LocalDate.of(2026, 11, 10));
            Reservation reservation = service.reserver(mPetit, lesMiserables);
            horloge.fixerDate(LocalDate.of(2026, 11, 19)); // limite mardi 24/11
            service.documentRendu(lesMiserables);

            // Le jour même de la date limite (24/11) : toujours valide
            horloge.fixerDate(LocalDate.of(2026, 11, 24));
            List<Reservation> expireesLe24 = service.expirerReservations();
            assertTrue(expireesLe24.isEmpty());
            assertEquals(StatutReservation.DISPONIBLE, reservation.statut());

            // Le lendemain (25/11) : expirée
            horloge.fixerDate(LocalDate.of(2026, 11, 25));
            List<Reservation> expireesLe25 = service.expirerReservations();
            assertEquals(List.of(reservation), expireesLe25);
            assertEquals(StatutReservation.EXPIREE, reservation.statut());
        }

        @Test
        @DisplayName("R9 : À l'expiration, la réservation suivante devient DISPONIBLE avec report au mardi si nécessaire")
        void passe_a_la_reservation_suivante_avec_regle_report_mardi() {
            emprunter(mmeDupont, lesMiserables, LocalDate.of(2026, 11, 1));
            horloge.fixerDate(LocalDate.of(2026, 11, 10));
            Reservation premiere = service.reserver(mPetit, lesMiserables);
            horloge.fixerDate(LocalDate.of(2026, 11, 12));
            Reservation deuxieme = service.reserver(mmeLeroy, lesMiserables);

            // Retour dimanche 15/11 -> limite mercredi 18/11
            horloge.fixerDate(LocalDate.of(2026, 11, 15));
            service.documentRendu(lesMiserables);
            assertEquals(LocalDate.of(2026, 11, 18), premiere.dateLimiteRetrait());

            // Expiration jeudi 19/11 -> deuxième devient DISPONIBLE : 19/11 + 3 = dimanche 22/11 -> mardi 24/11
            horloge.fixerDate(LocalDate.of(2026, 11, 19));
            List<Reservation> expirees = service.expirerReservations();

            assertEquals(List.of(premiere), expirees);
            assertEquals(StatutReservation.EXPIREE, premiere.statut());
            assertEquals(StatutReservation.DISPONIBLE, deuxieme.statut());
            assertEquals(LocalDate.of(2026, 11, 24), deuxieme.dateLimiteRetrait());
        }
    }

    @Test
    @DisplayName("Scénario complet de la spécification (Les Misérables)")
    void scenario_complet_specification() {
        // 1. Les Misérables est emprunté par Mme Dupont
        emprunter(mmeDupont, lesMiserables, LocalDate.of(2026, 11, 5));

        // 2. M. Petit réserve le mardi 10/11, puis Mme Leroy le jeudi 12/11
        horloge.fixerDate(LocalDate.of(2026, 11, 10));
        Reservation resaPetit = service.reserver(mPetit, lesMiserables);
        horloge.fixerDate(LocalDate.of(2026, 11, 12));
        Reservation resaLeroy = service.reserver(mmeLeroy, lesMiserables);
        assertEquals(StatutReservation.EN_ATTENTE, resaPetit.statut());
        assertEquals(StatutReservation.EN_ATTENTE, resaLeroy.statut());

        // 3. Mme Dupont rend le livre le jeudi 19/11 -> M. Petit disponible jusqu'au mardi 24/11
        horloge.fixerDate(LocalDate.of(2026, 11, 19));
        Optional<Reservation> miseADisposition = service.documentRendu(lesMiserables);
        assertEquals(Optional.of(resaPetit), miseADisposition);
        assertEquals(StatutReservation.DISPONIBLE, resaPetit.statut());
        assertEquals(LocalDate.of(2026, 11, 24), resaPetit.dateLimiteRetrait());
        assertEquals(StatutReservation.EN_ATTENTE, resaLeroy.statut());

        // 4. Mercredi 25/11 au matin -> M. Petit expire, Mme Leroy devient disponible jusqu'au samedi 28/11
        horloge.fixerDate(LocalDate.of(2026, 11, 25));
        List<Reservation> expirees = service.expirerReservations();
        assertEquals(List.of(resaPetit), expirees);
        assertEquals(StatutReservation.EXPIREE, resaPetit.statut());
        assertEquals(StatutReservation.DISPONIBLE, resaLeroy.statut());
        assertEquals(LocalDate.of(2026, 11, 28), resaLeroy.dateLimiteRetrait());
    }
}