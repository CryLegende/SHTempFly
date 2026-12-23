package org.Cry_Legende.sHTempFly.vote;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Le nombre de minutes de vol d'un vote, lu dans la réponse du site. */
class VoteOfferTest {

    private static final String PATH = "vote.gains.fly";

    private static String live(String gains) {
        return "{\"party\":null,\"vote\":{\"multiplier\":1,\"sites\":{\"1\":1},\"gains\":" + gains + ",\"ends_at\":null},\"prizes\":[]}";
    }

    @Test
    void leNombreEstAuBoutDuChemin() {
        assertEquals(10, VoteOffer.read(live("{\"keys\":1,\"key_type\":\"Vote\",\"afk\":15,\"fly\":10}"), PATH));
        assertEquals(20, VoteOffer.read(live("{\"fly\":\"20\"}"), PATH));
        assertEquals(5, VoteOffer.read("{\"minutes\":5}", "minutes"));
    }

    /** Une récompense sans vol se dit 0 : rien n'est proposé. */
    @Test
    void unVoteSansVol() {
        assertEquals(0, VoteOffer.read(live("{\"keys\":1,\"fly\":0}"), PATH));
    }

    /** Une réponse d'où le nombre a disparu n'est pas un zéro : le dernier nombre connu reste. */
    @Test
    void uneReponseSansLeNombreEstUneErreur() {
        for (String json : List.of(live("[]"), live("null"), "{}", "[]", "", "<html>Just a moment</html>", live("{\"fly\":-3}"), live("{\"fly\":99999}"),
            live("{\"fly\":\"beaucoup\"}"), live("{\"fly\":{}}"))) {
            assertTrue(assertThrows(IllegalArgumentException.class, () -> VoteOffer.read(json, PATH), json).getMessage().endsWith("."));
        }
    }
}
