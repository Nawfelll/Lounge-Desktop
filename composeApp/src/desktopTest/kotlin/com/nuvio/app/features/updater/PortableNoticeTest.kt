package com.nuvio.app.features.updater

import kotlin.test.*

class PortableNoticeTest {
    private val selector = AppUpdateAssetSelector(fileExtensions=listOf("-Windows-x64.zip"), portableWindows=true)
    private fun select(tag:String, asset:String, url:String, preview:Boolean=false, draft:Boolean=false): AppUpdate? {
        val json = """{"tag_name":"$tag","name":"Lounge","draft":$draft,"prerelease":$preview,"assets":[{"name":"old.exe","browser_download_url":"https://example.org/old.exe"},{"name":"$asset","browser_download_url":"$url"}]}"""
        return AppUpdaterRepository.selectUpdate(json,UpdateChannel.STABLE,emptyList(),selector)
    }

    @Test fun onlyOfficialPortableReleases() {
        val tag="v3.0.4"
        val file="Lounge-3.0.4-Windows-x64.zip"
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
        assertNull(portableDownload("v3.0.0"))
        assertNull(portableDownload("v3.0.2"))
        assertNull(portableDownload("v3.0.4-beta"))
        assertNull(portableDownload("v3.0.4/path"))
    }
}
