package com.nuvio.app.features.settings

import com.nawflix.friend.LoungeInstallation
import java.nio.file.Files
import kotlin.test.*

class LoungeInstallationTest {
    @Test fun testBuildCannotSelectRegularInstall(){
        val base=Files.createTempDirectory("lounge-alternate-")
        val dir=base.resolve("Programs/Lounge Desktop/3.0.4 - Test synchro")
        val app=Files.createDirectories(dir.resolve("app"))
        val launcher=Files.createFile(dir.resolve("Lounge.exe"))
        val tool=Files.createFile(app.resolve("Lounge.Maintenance.exe"))
        val marker=dir.resolve(".lounge-install")
        try{
            Files.writeString(marker,"Lounge Desktop 3.0.4 / standard")
            assertNull(LoungeInstallation.component(base,launcher,"3.0.4"))
            Files.writeString(marker,"Lounge Desktop 3.0.4 / sync-test / test")
            assertEquals(tool,LoungeInstallation.component(base,launcher,"3.0.4"))
            assertNull(LoungeInstallation.component(base,launcher,"3.0.3"))
        }finally{
            listOf(tool,launcher,marker,app,dir,dir.parent,dir.parent.parent,base).forEach{Files.deleteIfExists(it)}
        }
    }
    @Test fun onlyInstalledCopyCanRequestRemoval() {
        val base = Files.createTempDirectory("lounge-layout-test-")
        val folder = base.resolve("Programs/Lounge Desktop/3.0.3")
        val app = Files.createDirectories(folder.resolve("app"))
        val launcher = Files.createFile(folder.resolve("Lounge.exe"))
        val helper = Files.createFile(app.resolve("Lounge.Maintenance.exe"))
        val marker = folder.resolve(".lounge-install")
        fun locate() = LoungeInstallation.component(base, launcher, "3.0.3")
        try {
            assertNull(locate())
            Files.writeString(marker, "Lounge Desktop 3.0.2 / other")
            assertNull(locate())
            Files.writeString(marker, "Lounge Desktop 3.0.3 / test")
            assertEquals(helper, locate())
            assertNull(LoungeInstallation.component(base, base.resolve("Lounge.exe"), "3.0.3"))
            Files.delete(helper)
            assertNull(locate())
        } finally {
            listOf(helper,marker,launcher,app,folder,folder.parent,folder.parent.parent,base).forEach { Files.deleteIfExists(it) }
        }
    }
}
