package com.nawflix.friend

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.nuvio.app.features.party.PartyRepository
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.net.URL
import java.net.URLConnection
import java.net.URLStreamHandler

/** The groups page against the real service code, on this computer only: GROUPS_PORT names its port. */
class FriendGroupsTest {
    @get:Rule val ui=createComposeRule()

    private fun waitFor(label:String)=ui.waitUntil(15000){ui.onAllNodesWithText(label,substring=true).fetchSemanticsNodes().isNotEmpty()}
    private fun click(label:String){waitFor(label);ui.onAllNodesWithText(label).onFirst().performScrollTo().performClick()}
    private fun capture(name:String){
        val dir=System.getenv("NAWFLIX_SHOTS")?:return
        repeat(6){ui.waitForIdle();Thread.sleep(120)}
        javax.imageio.ImageIO.write(ui.onAllNodes(isRoot()).onLast().captureToImage().toAwtImage(),"png",java.io.File(dir,"groupe-$name.png"))
    }

    @Test fun aloneThenByCodeThenFriends(){
        val port=System.getenv("GROUPS_PORT")?.toInt()
        assumeTrue(port!=null)
        // Nothing may leave this computer: every address leads to the local service, or fails.
        URL.setURLStreamHandlerFactory{protocol->
            if(protocol!="https")null else object:URLStreamHandler(){
                override fun openConnection(u:URL):URLConnection=
                    if(u.host.endsWith(".workers.dev"))URL("http://127.0.0.1:$port"+u.file).openConnection() else throw java.io.IOException("offline")
            }
        }
        val host=FriendClient(friendDomain,"a1".repeat(32),{true},PartyRepository)
        val guest=FriendClient(friendDomain,"b2".repeat(32),{true},PartyRepository)
        val third=FriendClient(friendDomain,"c3".repeat(32),{true},PartyRepository)
        runBlocking{
            host.call("f-create"){put("name","Alice")}
            guest.call("f-create"){put("name","Bruno")}
            third.call("f-create"){put("name","Chloé")}
        }
        var who by mutableStateOf(host)
        var tick by mutableStateOf(0L)
        ui.setContent{
            Column(Modifier.fillMaxSize().background(Color(0xFF120E16)).verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
                key(who){FriendGroups(JsonObject(emptyMap()),who,tick,""){}}
            }
        }
        // The host opens a group alone, then makes its code.
        click("Nouveau groupe")

        ui.onNode(hasSetTextAction()).performTextInput("Ciné du jeudi")
        waitFor("Tu peux aussi le créer seul")
        click("Créer le groupe")
        click("Créer un code")
        waitFor("Changer le code")
        capture("code")
        val club=runBlocking{host.call("f-groups").rows("groups").single().str("id")}
        val code=runBlocking{host.call("f-group"){put("club",club)}.str("code")}
        assertEquals(true,isGroupCode(code))

        // Someone asks to join with it.
        ui.runOnIdle{who=guest}
        waitFor("Rejoindre avec un code")
        capture("accueil")
        ui.onNode(hasSetTextAction()).performScrollTo().performTextInput(code.lowercase())
        click("Demander à rejoindre")
        waitFor("Demande envoyée")
        waitFor("En attente de l’accord de Alice")
        capture("demande")
        runBlocking{third.call("f-ask-group"){put("code",code)}}

        // The host sees both and lets them in.
        ui.runOnIdle{who=host}
        waitFor("2 demandes à traiter")
        click("Ciné du jeudi")
        click("Membres (2)")
        waitFor("Demandes pour rejoindre")
        capture("demandes")
        click("Accepter")
        waitFor("Membres (1)")
        click("Accepter")
        ui.waitUntil(15000){ui.onAllNodesWithText("Demandes pour rejoindre").fetchSemanticsNodes().isEmpty()}

        // Members who did not know each other become friends from the group.
        ui.runOnIdle{who=guest}
        click("Ciné du jeudi")
        click("Membres")
        waitFor("Chloé")
        capture("membres")
        assertEquals(2,ui.onAllNodesWithText("Ajouter en ami").fetchSemanticsNodes().size)
        click("Ajouter en ami")
        waitFor("Demande d’ami envoyée.")
        waitFor("Demande envoyée")
        ui.waitUntil(15000){ui.onAllNodesWithText("Ajouter en ami").fetchSemanticsNodes().size==1}
        click("Ajouter en ami")
        ui.waitUntil(15000){ui.onAllNodesWithText("Ajouter en ami").fetchSemanticsNodes().isEmpty()}

        ui.runOnIdle{who=third}
        click("Ciné du jeudi")
        click("Membres")
        click("Accepter en ami")
        waitFor("Vous êtes maintenant amis.")
        capture("amis")
        runBlocking{
            val friends=third.call("f-state").rows("contacts").filter{it.str("kind")=="friend"}
            assertEquals(listOf("Bruno"),friends.map{it.str("name")})
        }
    }
}
