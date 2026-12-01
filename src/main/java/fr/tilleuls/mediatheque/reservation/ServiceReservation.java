package fr.tilleuls.mediatheque.reservation;

import fr.tilleuls.mediatheque.emprunt.EmpruntRepository;
import fr.tilleuls.mediatheque.model.Adherent;
import fr.tilleuls.mediatheque.model.Categorie;
import fr.tilleuls.mediatheque.model.Document;
import fr.tilleuls.mediatheque.model.Reservation;
import fr.tilleuls.mediatheque.model.StatutReservation;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Réservations de documents.
 * Règles métier : docs/SPEC_RESERVATION.md
 */
public class ServiceReservation {

    private final ReservationRepository reservations;
    private final EmpruntRepository emprunts;
    private final Clock horloge;

    public ServiceReservation(ReservationRepository reservations, EmpruntRepository emprunts, Clock horloge) {
        this.reservations = reservations;
        this.emprunts = emprunts;
        this.horloge = horloge;
    }

    /**
     * US 1 : un adhérent réserve un document.
     *
     * @throws ReservationRefuseeException si la réservation n'est pas possible
     */
    public Reservation reserver(Adherent adherent, Document document) {
        if (!emprunts.estEmprunte(document.code())) {
            throw new ReservationRefuseeException(
                    "Impossible de réserver ce document : il est actuellement disponible en rayon.");
        }

        List<Reservation> reservationsEnCoursAdherent = reservations.deLAdherent(adherent.numero()).stream()
                .filter(this::estEnCours)
                .toList();

        boolean dejaReserve = reservationsEnCoursAdherent.stream()
                .anyMatch(r -> r.document().code().equals(document.code()));
        if (dejaReserve) {
            throw new ReservationRefuseeException(
                    "L'adhérent a déjà une réservation en cours pour ce document.");
        }

        int plafondReservations = adherent.categorie() == Categorie.ENFANT ? 1 : 3;
        if (reservationsEnCoursAdherent.size() >= plafondReservations) {
            throw new ReservationRefuseeException(
                    "L'adhérent a atteint son plafond de " + plafondReservations + " réservation(s) en cours.");
        }

        Reservation reservation = new Reservation(adherent, document, LocalDate.now(horloge));
        reservations.enregistrer(reservation);
        return reservation;
    }

    /**
     * US 2 : le document vient d'être rendu à l'accueil.
     *
     * @return la réservation mise à disposition, ou vide si personne n'attendait ce document
     */
    public Optional<Reservation> documentRendu(Document document) {
        return mettreProchaineReservationADisposition(document, LocalDate.now(horloge));
    }

    /**
     * US 3 : traitement lancé chaque matin par l'accueil.
     *
     * @return les réservations qui viennent d'expirer
     */
    public List<Reservation> expirerReservations() {
        LocalDate aujourdhui = LocalDate.now(horloge);
        List<Reservation> expirees = new ArrayList<>();

        for (Reservation reservation : reservations.toutes()) {
            if (reservation.statut() == StatutReservation.DISPONIBLE
                    && aujourdhui.isAfter(reservation.dateLimiteRetrait())) {
                reservation.expirer();
                expirees.add(reservation);
                mettreProchaineReservationADisposition(reservation.document(), aujourdhui);
            }
        }

        return List.copyOf(expirees);
    }

    private boolean estEnCours(Reservation reservation) {
        return reservation.statut() == StatutReservation.EN_ATTENTE
                || reservation.statut() == StatutReservation.DISPONIBLE;
    }

    private Optional<Reservation> mettreProchaineReservationADisposition(Document document, LocalDate dateReference) {
        Optional<Reservation> prochaine = reservations.duDocument(document.code()).stream()
                .filter(r -> r.statut() == StatutReservation.EN_ATTENTE)
                .findFirst();

        prochaine.ifPresent(r -> r.mettreADisposition(calculerDateLimiteRetrait(dateReference)));
        return prochaine;
    }

    private LocalDate calculerDateLimiteRetrait(LocalDate dateDebut) {
        LocalDate dateLimite = dateDebut.plusDays(3);
        if (dateLimite.getDayOfWeek() == DayOfWeek.SUNDAY) {
            return dateLimite.plusDays(2);
        }
        if (dateLimite.getDayOfWeek() == DayOfWeek.MONDAY) {
            return dateLimite.plusDays(1);
        }
        return dateLimite;
    }
}