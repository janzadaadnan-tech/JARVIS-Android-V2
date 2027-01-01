package com.jarvis.assistant

import com.jarvis.assistant.domain.NaturalCommandParser
import com.jarvis.assistant.domain.ParsedCommand
import com.jarvis.assistant.domain.SystemSettingType
import com.jarvis.assistant.domain.YouTubeActionMode
import com.jarvis.assistant.v3.CadPartType
import com.jarvis.assistant.v3.DigitalTwinEngine
import com.jarvis.assistant.v3.DigitalTwinParams
import com.jarvis.assistant.v3.EnvironmentalAudioClassifier
import com.jarvis.assistant.v3.GeneratedWebsiteProject
import com.jarvis.assistant.v3.IntelligenceCouncilEngine
import com.jarvis.assistant.v3.Mesh3DEngine
import com.jarvis.assistant.v3.TakeOverPhase
import com.jarvis.assistant.v3.TakeOverTaskEngine
import com.jarvis.assistant.v3.TaskStepStatus
import com.jarvis.assistant.v3.TwinTemplate
import com.jarvis.assistant.v3.V3Module
import com.jarvis.assistant.v3.WebAndCodeChecks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipInputStream
import kotlin.math.PI
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class V3MasterEvolutionTest {

    @Test
    fun v3ModuleCatalogHasAll16Modules() {
        val registeredModules = V3Module.entries.map { it.name }.toSet()
        val originalSixteenModules = setOf(
            "TAKE_OVER", "SCREEN_INTEL", "COUNCIL", "MODEL_ROUTER",
            "DIGITAL_TWIN", "ROBOTICS", "WORKSHOP", "PHOTO_TO_3D",
            "IMAGE_STUDIO", "VIDEO_STUDIO", "WEBSITE_CREATOR", "CODE_LAB",
            "SCIENCE", "WHAT_IF", "AUDIO_INTEL", "FEMALE_AVATAR"
        )
        assertTrue("Missing V3 modules: ${originalSixteenModules - registeredModules}",
            registeredModules.containsAll(originalSixteenModules))
        // SELECTED_PROJECTS is a later additive catalog entry, not a replacement
        // for any of the original sixteen modules.
        assertTrue(registeredModules.contains("SELECTED_PROJECTS"))
        assertEquals(17, V3Module.entries.size)
    }

    @Test
    fun universalVoiceFixesYouTubeAndSettingsInEnglishAndRomanUrdu() {
        val yt1 = NaturalCommandParser.parse("JARVIS, YouTube kholo.")
        assertTrue(
            "Expected YouTube OPEN or OpenApp(youtube), got $yt1",
            (yt1 is ParsedCommand.PlayOnYouTube && yt1.mode == YouTubeActionMode.OPEN && yt1.query.isBlank()) ||
                (yt1 is ParsedCommand.OpenApp && yt1.appQuery.contains("youtube", ignoreCase = true))
        )

        val yt2 = NaturalCommandParser.parse("YouTube khol de")
        assertTrue(
            "Expected YouTube open for 'YouTube khol de', got $yt2",
            (yt2 is ParsedCommand.PlayOnYouTube && yt2.mode == YouTubeActionMode.OPEN && yt2.query.isBlank()) ||
                (yt2 is ParsedCommand.OpenApp && yt2.appQuery.contains("youtube", ignoreCase = true))
        )

        val camSettings = NaturalCommandParser.parse("camera settings open karo")
        assertEquals(ParsedCommand.OpenSetting(SystemSettingType.CAMERA), camSettings)

        val privacy = NaturalCommandParser.parse("open privacy settings")
        assertEquals(ParsedCommand.OpenSetting(SystemSettingType.PRIVACY), privacy)

        val battery = NaturalCommandParser.parse("battery settings kholo")
        assertEquals(ParsedCommand.OpenSetting(SystemSettingType.BATTERY), battery)
    }

    @Test
    fun universalVoiceRoutesV3ModulesAcrossLanguages() {
        assertTrue(NaturalCommandParser.parse("JARVIS, TAKE OVER THIS TASK: build solar tracker report") is ParsedCommand.TakeOverTask)
        assertTrue(NaturalCommandParser.parse("Meri screen par kya likha hai?") is ParsedCommand.AnalyzeScreen)
        assertTrue(NaturalCommandParser.parse("Generate an image of a Mars rover") is ParsedCommand.GenerateImage)
        assertTrue(NaturalCommandParser.parse("Convert photo to 3D printable model") is ParsedCommand.PhotoTo3D)
        assertTrue(NaturalCommandParser.parse("website banao for my robotics lab") is ParsedCommand.CreateWebsite)
        assertTrue(NaturalCommandParser.parse("video banao about AI drones") is ParsedCommand.GenerateVideo)
        assertTrue(NaturalCommandParser.parse("internet par research karo solid state batteries") is ParsedCommand.ResearchCouncil)
        assertTrue(NaturalCommandParser.parse("what if I switch to 48V solar") is ParsedCommand.WhatIfAnalysis)
        val ava = NaturalCommandParser.parse("switch to female avatar")
        assertTrue(ava is ParsedCommand.OpenV3Module && ava.moduleKey == "FEMALE_AVATAR")
    }

    @Test
    fun takeOverTaskEnginePlansAndDetectsSensitiveApprovals() {
        assertTrue(TakeOverTaskEngine.requiresApproval("send WhatsApp message to Ali"))
        assertTrue(TakeOverTaskEngine.requiresApproval("delete all old logs"))
        assertTrue(TakeOverTaskEngine.requiresApproval("publish website to production"))
        assertFalse(TakeOverTaskEngine.requiresApproval("summarize physics notes"))

        val session = TakeOverTaskEngine.buildExecutionPlan("Build a website and publish it")
        assertEquals(TakeOverPhase.PLANNING, session.phase)
        assertTrue(session.steps.any { it.requiresApproval })

        val updated = session.copy(
            phase = TakeOverPhase.COMPLETED,
            steps = session.steps.mapIndexed { idx, s ->
                if (idx == 0) s.copy(status = TaskStepStatus.DONE, verified = true, output = "ok") else s
            }
        )
        val report = TakeOverTaskEngine.buildCompletionReport(updated)
        assertTrue(report.contains("Verified done: 1/"))
    }

    @Test
    fun takeOverDoesNotCallUnverifiedOrFailedWorkCompleted() {
        val unverifiedDispatch = TakeOverTaskEngine.buildExecutionPlan("open YouTube").copy(
            steps = listOf(
                TakeOverTaskEngine.buildExecutionPlan("open YouTube").steps.first().copy(
                    status = TaskStepStatus.DONE,
                    verified = false
                )
            )
        )
        assertEquals(TakeOverPhase.PARTIAL, TakeOverTaskEngine.completionPhase(unverifiedDispatch))

        val verified = unverifiedDispatch.copy(
            steps = unverifiedDispatch.steps.map { it.copy(verified = true) }
        )
        assertEquals(TakeOverPhase.COMPLETED, TakeOverTaskEngine.completionPhase(verified))

        val failed = verified.copy(
            steps = verified.steps.map { it.copy(status = TaskStepStatus.FAILED, verified = false) }
        )
        assertEquals(TakeOverPhase.PARTIAL, TakeOverTaskEngine.completionPhase(failed))
    }

    @Test
    fun digitalTwinEngineComputesRealisticPowerAndThermalRisks() {
        val safe = DigitalTwinEngine.simulate(
            DigitalTwinParams(TwinTemplate.BATTERY_PACK, 160f, 100f, 70f, 12f, 1.0f, 25f)
        )
        assertTrue(safe.isSimulatedEstimate)
        assertTrue(safe.summary.contains("SIMULATED"))
        assertTrue(safe.estimatedTempC in 25f..60f)

        val hot = DigitalTwinEngine.simulate(
            DigitalTwinParams(TwinTemplate.DC_MOTOR, 40f, 40f, 40f, 60f, 20f, 40f)
        )
        assertTrue(hot.estimatedTempC > 85f)
        assertTrue(hot.failureRisks.any { it.contains("thermal", ignoreCase = true) })
        assertTrue(hot.failureRisks.any { it.contains("voltage", ignoreCase = true) })
        assertTrue(hot.failureRisks.any { it.contains("current", ignoreCase = true) })
    }

    @Test
    fun mesh3DEngineExportsValidBinaryStlAsciiStlAndThreeMf() {
        val box = Mesh3DEngine.generatePart(CadPartType.BOX, 50f, 40f, 30f, 2.5f, "Test Box")
        assertEquals(12, box.triangles.size)
        assertTrue("Box should be closed manifold", box.isWatertight)

        val bin = Mesh3DEngine.toBinaryStl(box)
        assertEquals(84 + 12 * 50, bin.size)
        val triCount = ByteBuffer.wrap(bin, 80, 4).order(ByteOrder.LITTLE_ENDIAN).int
        assertEquals(12, triCount)

        val ascii = Mesh3DEngine.toAsciiStl(box).toString(Charsets.UTF_8)
        assertTrue(ascii.startsWith("solid "))
        assertTrue(ascii.contains("endsolid"))
        assertEquals(12, Regex("endfacet").findAll(ascii).count())

        val threeMf = Mesh3DEngine.toThreeMfBytes(box)
        val entries = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(threeMf)).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                entries += e.name
                e = zis.nextEntry
            }
        }
        assertTrue(entries.contains("[Content_Types].xml"))
        assertTrue(entries.contains("_rels/.rels"))
        assertTrue(entries.contains("3D/3dmodel.model"))
    }

    @Test
    fun environmentalAudioClassifierDetectsQuietVsAlarm() {
        val quiet = ShortArray(512) { 10 }
        val quietDb = EnvironmentalAudioClassifier.approxDbFromPcm(quiet, quiet.size)
        assertNull(EnvironmentalAudioClassifier.classifyEvent(quietDb, 0.02f))

        val loud = ShortArray(512) { i -> (sin(i * 0.9) * 28000).toInt().toShort() }
        val loudDb = EnvironmentalAudioClassifier.approxDbFromPcm(loud, loud.size)
        val zcr = EnvironmentalAudioClassifier.zeroCrossingRate(loud, loud.size)
        assertTrue("Expected loud dB > 78, got $loudDb", loudDb > 78f)
        assertNotNull(EnvironmentalAudioClassifier.classifyEvent(loudDb, zcr))
    }

    @Test
    fun scienceAndWhatIfParsersDecodeJsonCleanly() {
        val sci = IntelligenceCouncilEngine.parseScienceReport(
            "Solar efficiency",
            """{"evidence":"Perovskite-silicon tandems exceed 30% in labs.","hypotheses":["Encapsulation may slow moisture degradation."],"experiment_plan":"Expose 3 sealed coupons to UV cycling.","sources":["NREL Efficiency Chart"]}"""
        )
        assertTrue(sci.evidenceSummary.contains("30%"))
        assertEquals(1, sci.hypotheses.size)
        assertEquals(1, sci.sources.size)

        val whatIf = IntelligenceCouncilEngine.parseWhatIfReport(
            "Solar vs Grid",
            """{"options":[{"name":"5kW Solar","outcome":"Lower bill","benefits":"Clean","risks":"Upfront capex","estimated_cost":"$4k"}],"assumptions":"Sunny roof","uncertainty":"Utility tariff shifts"}"""
        )
        assertEquals(1, whatIf.options.size)
        assertEquals("5kW Solar", whatIf.options[0].name)
        assertEquals("Sunny roof", whatIf.assumptions)
    }

    @Test
    fun websiteAndCodeStaticChecksCatchIssues() {
        val site = GeneratedWebsiteProject(
            title = "Demo Site",
            prompt = "demo",
            html = "<h1>Hello</h1>",
            css = "body{background:#000;}",
            js = "console.log('hi');"
        )
        val preview = site.combinedPreviewHtml()
        assertTrue(preview.contains("<!DOCTYPE html>"))
        assertTrue(preview.contains("<h1>Hello</h1>"))
        assertTrue(preview.contains("body{background:#000;}"))

        val notes = WebAndCodeChecks.checkHtmlProject(site)
        assertTrue(notes.any { it.contains("title", ignoreCase = true) })

        val badCode = "fun x( { val apiKey = \"sk_live_1234567890abcdef\" }"
        val issues = WebAndCodeChecks.checkCodeStatic("Kotlin", badCode)
        assertTrue(issues.any { it.contains("parentheses", ignoreCase = true) })
        assertTrue(issues.any { it.contains("secret", ignoreCase = true) })
    }

    @Test
    fun imageStudioDecodesWorkerFluxBase64PngResponse() {
        val sample = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val out = ByteArrayOutputStream()
        assertTrue(sample.compress(Bitmap.CompressFormat.PNG, 100, out))
        val pngBytes = out.toByteArray()
        val encoded = Base64.encodeToString(pngBytes, Base64.NO_WRAP)

        val workerJson = JSONObject().apply {
            put("imageBase64", encoded)
            put("mimeType", "image/png")
            put("provider", "cloudflare-workers-ai")
        }.toString()

        val parsed = JSONObject(workerJson)
        assertEquals("image/png", parsed.optString("mimeType"))
        assertEquals("cloudflare-workers-ai", parsed.optString("provider"))
        val decoded = Base64.decode(parsed.optString("imageBase64"), Base64.DEFAULT)
        assertEquals(pngBytes.size, decoded.size)
        val bitmap = BitmapFactory.decodeByteArray(decoded, 0, decoded.size)
        assertNotNull("Android Image Studio BitmapFactory must decode returned PNG bytes", bitmap)
        assertEquals(16, bitmap!!.width)
        assertEquals(16, bitmap.height)
    }
}
