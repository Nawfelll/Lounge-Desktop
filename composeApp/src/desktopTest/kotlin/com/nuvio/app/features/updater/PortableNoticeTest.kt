package com.nuvio.app.features.updater

import kotlin.test.*

class PortableNoticeTest {
    private val selector = AppUpdateAssetSelector(fileExtensions=listOf("-Windows-x64.exe"), windowsSetup=true)
    private fun select(tag:String, asset:String, url:String, preview:Boolean=false, draft:Boolean=false): AppUpdate? {
        val json = """{"tag_name":"$tag","name":"Lounge","draft":$draft,"prerelease":$preview,"assets":[{"name":"old.exe","browser_download_url":"https://example.org/old.exe"},{"name":"$asset","browser_download_url":"$url"}]}"""
        return AppUpdaterRepository.selectUpdate(json,UpdateChannel.STABLE,emptyList(),selector)
    }

    @Test fun onlyOfficialSingleInstallerReleases() {
        val tag="v3.0.4"
        val file="Lounge-Installation-3.0.4-Windows-x64.exe"
        val url="https://github.com/Nawfelll/Lounge-Desktop/releases/download/$tag/$file"
        val next=assertNotNull(select(tag,file,url))
        assertEquals(url,next.assetUrl)
        assertTrue(VersionUtils.isRemoteNewer(next.tag,"3.0.3"))
        assertFalse(VersionUtils.isRemoteNewer(next.tag,"3.0.4"))
        assertFalse(VersionUtils.isRemoteNewer(next.tag,"3.1.0"))
        assertNull(select(tag,file,url,preview=true))
        assertNull(select(tag,file,url,draft=true))
        assertNull(select(tag,file,url.replace("Nawfelll","other")))
        assertNull(select(tag,"Lounge.exe",url))
        assertNull(select(tag,"Lounge.msi",url))
        assertNull(windowsSetupUrl("v3.0.0"))
        assertNull(windowsSetupUrl("v3.0.2"))
        assertTrue(windowsSetupUrl("v3.0.3")!!.endsWith("Lounge-Installation-3.0.3-Windows-x64.exe"))
        assertNull(select(tag, file.replace(".exe", ".zip"), url.replace(".exe", ".zip")))
        assertNull(windowsSetupUrl("v3.0.4-beta"))
        assertNull(windowsSetupUrl("v3.0.4/path"))
    }
}
