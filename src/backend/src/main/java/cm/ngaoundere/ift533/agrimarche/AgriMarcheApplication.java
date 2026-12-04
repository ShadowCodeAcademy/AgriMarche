package cm.ngaoundere.ift533.agrimarche;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * AgriMarche - place de marche des produits vivriers de l'Adamaoua.
 *
 * <p>Projet IFT533 (Bases de donnees non structurees) : MongoDB (document,
 * jeu de repliques 3 noeuds, transactions multi-documents) + Redis (cache,
 * paniers ephemeres, ensembles tries, compteurs).</p>
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class AgriMarcheApplication {

    public static void main(String[] args) {
        SpringApplication.run(AgriMarcheApplication.class, args);
    }
}
