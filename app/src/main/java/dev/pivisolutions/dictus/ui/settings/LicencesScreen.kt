package dev.pivisolutions.dictus.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pivisolutions.dictus.R
import dev.pivisolutions.dictus.core.theme.DictusColors
import dev.pivisolutions.dictus.core.theme.LocalDictusColors

/**
 * Dedicated licences screen matching iOS LicensesView.
 *
 * Displays OSS licenses in two sections:
 * 1. Auto-generated Maven dependencies from cashapp/licensee artifacts.json
 * 2. Manual entries for vendored/non-Maven dependencies (whisper.cpp, sherpa-onnx, Parakeet, Hex
 *    and the sources of its spatial autocorrect models, FrequencyWords, Dictus)
 *
 * WHY this approach: cashapp/licensee auto-discovers all transitive Maven dependencies at
 * build time and bundles artifacts.json into Android assets. This ensures the license list
 * never goes stale. Non-Maven deps (NDK source, model weights) are manually listed below.
 */
@Composable
fun LicencesScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()),
    ) {
        // Top bar with back button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.licences_back_cd),
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            Text(
                text = stringResource(R.string.licences_title),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        val openLink = { url: String ->
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }

        // Load auto-generated licenses from licensee plugin (generated at build time)
        val mavenLicenses = remember {
            try {
                val json = context.assets.open("app/cash/licensee/artifacts.json")
                    .bufferedReader()
                    .use { it.readText() }
                parseLicenseeArtifacts(json)
            } catch (e: Exception) {
                emptyList()
            }
        }

        // Render auto-generated Maven dependency entries first
        mavenLicenses.forEach { dep ->
            LicenceBlock(
                name = "${dep.groupId}:${dep.artifactId}",
                author = "v${dep.version}",
                url = dep.scmUrl ?: dep.spdxUrl,
                licenceText = "${dep.spdxName}\n${dep.spdxUrl}",
                onLinkClick = openLink,
            )
            Spacer(modifier = Modifier.height(24.dp))
        }

        // Section header for vendored / non-Maven dependencies
        if (mavenLicenses.isNotEmpty()) {
            Text(
                text = "Vendored & Non-Maven",
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        // whisper.cpp — vendored NDK source in third_party/whisper.cpp (MIT)
        LicenceBlock(
            name = "whisper.cpp",
            author = "Georgi Gerganov",
            url = "https://github.com/ggerganov/whisper.cpp",
            licenceText = mitLicence("Copyright (c) 2023-2026 The ggml authors"),
            onLinkClick = openLink,
        )

        Spacer(modifier = Modifier.height(24.dp))

        // sherpa-onnx — Kotlin API vendored as source in asr/ module (Apache 2.0)
        LicenceBlock(
            name = "sherpa-onnx",
            author = "Next-gen Kaldi (k2-fsa)",
            url = "https://github.com/k2-fsa/sherpa-onnx",
            licenceText = "Apache License, Version 2.0\n\nCopyright (c) 2023-2026 k2-fsa\n\nLicensed under the Apache License, Version 2.0. You may obtain a copy of the License at http://www.apache.org/licenses/LICENSE-2.0",
            onLinkClick = openLink,
        )

        Spacer(modifier = Modifier.height(24.dp))

        // NVIDIA Parakeet models — data assets, not code (CC-BY-4.0)
        LicenceBlock(
            name = "NVIDIA Parakeet",
            author = "NVIDIA Corporation",
            url = "https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3",
            licenceText = "CC-BY-4.0\n\nCopyright (c) 2024-2026 NVIDIA Corporation\n\nParakeet models are licensed under Creative Commons Attribution 4.0 International (CC-BY-4.0).",
            onLinkClick = openLink,
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Google Books n-gram frequency data packaged as transformed offline assets (CC BY 3.0)
        LicenceBlock(
            name = "Google Books Ngram Corpus",
            author = "Google Books / orgtre frequency extracts",
            url = "https://github.com/orgtre/google-books-ngram-frequency",
            licenceText = "CC BY 3.0 Unported\n\nFrench and English frequency extracts were filtered, normalized, seeded, capped, and converted to Dictus NGRM v1 assets. Spanish and German 1-, 2-, and 3-gram extracts were filtered and normalized, with no authored Spanish or German n-gram seeds, and converted to Dictus DTRI v1 and NGRM v1 assets. Exact source revisions and hashes are documented in docs/ngram-assets-provenance.md.\n\nhttps://creativecommons.org/licenses/by/3.0/",
            onLinkClick = openLink,
        )

        Spacer(modifier = Modifier.height(24.dp))

        // SCOWL's copyright file, shipped verbatim: its WordNet, VarCon and Ispell notices ask for it.
        val scowlNotice = remember {
            val copyright = try {
                context.assets.open("licences/scowl-2020.12.07.txt").bufferedReader().use { it.readText() }
            } catch (e: Exception) {
                ""
            }
            SCOWL_INTRO + "\n\n" + copyright
        }

        // Hex credits the long-press accent lists (#406), the spatial autocorrect (#385) and the
        // space-bar trackpad's row layout (#567, ported through Dictus iOS):
        // Hex's decoder, ported code, and where its two models come from. Google Books asks for
        // the attribution, SCOWL's notice travels with its output, and fr.hextm, derived from
        // Grammalecte's dictionary, is offered under the MPL 2.0.
        LicenceBlock(
            name = "Hex",
            author = "Christopher Langton",
            url = "https://github.com/anomalyco/hex",
            licenceText = "The keyboard's long-press accent lists, per language, its spatial " +
                "autocorrect decoder and the layout its space-bar trackpad moves the cursor " +
                "up and down through come from Hex.\n\n" +
                mitLicence("Copyright (c) 2026 Christopher Langton"),
            onLinkClick = openLink,
        )

        Spacer(modifier = Modifier.height(24.dp))

        LicenceBlock(
            name = "Google Books Ngram (spatial autocorrect, swipe typing)",
            author = "Google",
            url = "https://storage.googleapis.com/books/ngrams/books/datasetsv3.html",
            licenceText = GOOGLE_BOOKS_SPATIAL_NOTICE,
            onLinkClick = openLink,
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Swipe typing's German and Spanish models (#432): the German wordlist (CC0) asks for no
        // credit and is credited anyway, as on iOS; es.hextm (RLA-ES, below) is offered under the
        // MPL 1.1, as Hex offers it.
        LicenceBlock(
            name = "German wordlist",
            author = "Markus Enzenberger and contributors",
            url = "https://github.com/enz/german-wordlist",
            licenceText = GERMAN_WORDLIST_NOTICE,
            onLinkClick = openLink,
        )

        Spacer(modifier = Modifier.height(24.dp))

        LicenceBlock(
            name = "Grammalecte (dictionnaire français)",
            author = "Olivier R. and contributors",
            url = "https://grammalecte.net",
            licenceText = GRAMMALECTE_NOTICE,
            onLinkClick = openLink,
        )

        Spacer(modifier = Modifier.height(24.dp))

        LicenceBlock(
            name = "RLA-ES (diccionario español)",
            author = "Santiago Bosio and contributors",
            url = "https://github.com/sbosio/rla-es",
            licenceText = RLA_ES_NOTICE,
            onLinkClick = openLink,
        )

        Spacer(modifier = Modifier.height(24.dp))

        LicenceBlock(
            name = "SCOWL",
            author = "Kevin Atkinson",
            url = "http://wordlist.aspell.net",
            licenceText = scowlNotice,
            onLinkClick = openLink,
        )

        Spacer(modifier = Modifier.height(24.dp))

        // The keyboard's everyday French words (#435): CC BY-SA 4.0 asks for the credit. Unlike the
        // notices above, this one is translated (Pierre, 2026-12-01).
        LicenceBlock(
            name = "FrequencyWords",
            author = "Hermit Dave",
            url = "https://github.com/hermitdave/FrequencyWords",
            licenceText = stringResource(R.string.licences_frequencywords_notice),
            onLinkClick = openLink,
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Dictus itself
        LicenceBlock(
            name = "Dictus",
            author = "Get Dictus",
            url = "https://github.com/getdictus/dictus",
            licenceText = mitLicence("Copyright (c) 2026 Get Dictus"),
            onLinkClick = openLink,
        )

        Spacer(modifier = Modifier.height(32.dp))
    }
}

/**
 * Parsed representation of a single entry from cashapp/licensee artifacts.json.
 *
 * artifacts.json structure:
 * [{ "groupId": "...", "artifactId": "...", "version": "...",
 *    "spdxLicenses": [{"identifier": "MIT", "name": "...", "url": "..."}],
 *    "scm": {"url": "https://..."} }]
 */
private data class MavenLicense(
    val groupId: String,
    val artifactId: String,
    val version: String,
    val spdxId: String,
    val spdxName: String,
    val spdxUrl: String,
    val scmUrl: String?,
)

/**
 * Parses the JSON string from cashapp/licensee artifacts.json into a list of MavenLicense entries.
 *
 * Uses org.json.JSONArray from the Android SDK (zero new dependency).
 */
private fun parseLicenseeArtifacts(json: String): List<MavenLicense> {
    val array = org.json.JSONArray(json)
    return (0 until array.length()).map { i ->
        val obj = array.getJSONObject(i)
        val spdx = obj.optJSONArray("spdxLicenses")?.optJSONObject(0)
        val scm = obj.optJSONObject("scm")
        MavenLicense(
            groupId = obj.optString("groupId", ""),
            artifactId = obj.optString("artifactId", ""),
            version = obj.optString("version", ""),
            spdxId = spdx?.optString("identifier", "Unknown") ?: "Unknown",
            spdxName = spdx?.optString("name", "Unknown License") ?: "Unknown License",
            spdxUrl = spdx?.optString("url", "") ?: "",
            scmUrl = scm?.optString("url"),
        )
    }
}

@Composable
private fun LicenceBlock(
    name: String,
    author: String,
    url: String,
    licenceText: String,
    onLinkClick: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Text(
            text = name,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = author,
            color = LocalDictusColors.current.textSecondary,
            fontSize = 14.sp,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = url,
            color = DictusColors.Accent,
            fontSize = 14.sp,
            modifier = Modifier.clickable { onLinkClick(url) },
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = licenceText,
            color = LocalDictusColors.current.textSecondary,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            lineHeight = 16.sp,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surface)
                .padding(12.dp),
        )
    }
}

private fun mitLicence(copyright: String): String = """
MIT License

$copyright

Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
""".trimIndent()

// Legal notices stay in English, like the other licences on this screen. The same text as iOS
// (getdictus/dictus-ios#1013, DictusApp/Views/LicensesView.swift at 48acfa2c), whose models these
// are; Android's es and de models serve swipe typing only, so their notices say so.
private const val GOOGLE_BOOKS_SPATIAL_NOTICE =
    "The keyboard's spatial autocorrect and swipe typing models (fr.hextm, en.hextm, es.hextm, " +
        "de.hextm) and the German capitals table (de.capitals) are built from the Google Books Ngram " +
        "Viewer data, version 3 (2020-02-17), by Google, licensed under the Creative Commons " +
        "Attribution 3.0 Unported License (https://creativecommons.org/licenses/by/3.0/). Word and " +
        "word-pair counts are summed over 1980-2019, lowercased and kept only for words in the word " +
        "lists below, probabilities quantized; for German, the share of capitalised uses is computed " +
        "per word. The English and Spanish models are Hex's; the French and German ones Dictus's, " +
        "built with Hex's script.\n\n" +
        "The swipe decoder and German capitalisation rules also come from Hex. See the Hex " +
        "notice above."

private const val GRAMMALECTE_NOTICE =
    "The French spatial autocorrect model (fr.hextm) keeps only the words the \"Classique\" French " +
        "dictionary of Grammalecte accepts (LibreOffice's fr_FR dictionary, version 7.7). That " +
        "dictionary is licensed under the Mozilla Public License, version 2.0 " +
        "(https://mozilla.org/MPL/2.0/). Its source form is available at " +
        "https://github.com/LibreOffice/dictionaries/tree/master/fr_FR. The model file fr.hextm, " +
        "derived from it, is offered under the same licence; the script that builds it is " +
        "tools/typing-model/build-typing-model.py in https://github.com/getdictus/dictus-ios."

private const val RLA_ES_NOTICE =
    "The Spanish swipe typing model (es.hextm) is Hex's file, unmodified " +
        "(https://github.com/anomalyco/hex, commit c14df5a4). It keeps only the spellings of the " +
        "RLA-ES Hunspell dictionaries (es_ES and es_MX), coordinated by Santiago Bosio, used under the " +
        "Mozilla Public License, version 1.1 (https://www.mozilla.org/MPL/1.1/). Their source form is " +
        "available at https://github.com/LibreOffice/dictionaries/tree/762abe74008b94b2ff06db6f4024b59a8254c467/es. " +
        "The model file es.hextm, derived from them, is offered under the same licence."

private const val GERMAN_WORDLIST_NOTICE =
    "The German swipe typing model (de.hextm) and its capitals table (de.capitals) keep only the " +
        "words of \"German wordlist\" by Markus Enzenberger and contributors " +
        "(https://github.com/enz/german-wordlist, commit 1071d87d), dedicated to the public domain " +
        "under CC0 1.0 Universal (https://creativecommons.org/publicdomain/zero/1.0/)."

private const val SCOWL_INTRO =
    "The English spatial autocorrect model (en.hextm) keeps only the words of SCOWL (Spell Checker " +
        "Oriented Word Lists) and VarCon 2020.12.07, sizes up to 70. Its copyright file, verbatim:"
