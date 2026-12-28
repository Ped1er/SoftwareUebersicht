// Übernimmt die Icon-Pfade (Material Symbols Rounded, Apache 2.0) aus dem Original
const js=require('fs').readFileSync(process.argv[2],'utf8');const IC=eval('('+/const IC=(\{.*?\});/s.exec(js)[1]+')');
const {writeFileSync}=require('fs');
writeFileSync(process.argv[3],`package de.local.softwareuebersicht.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp

/** Material Symbols Rounded von Google, Lizenz Apache 2.0. Erzeugt mit tools/icons.cjs. */
object Ic {
    private val cache = HashMap<String, ImageVector>()
    operator fun get(name: String): ImageVector = cache.getOrPut(name) {
        ImageVector.Builder(name, 24.dp, 24.dp, 960f, 960f).apply {
            group(translationY = 960f) { addPath(addPathNodes(paths.getValue(name)), fill = SolidColor(Color.Black)) }
        }.build()
    }
    private val paths = mapOf(
${Object.entries(IC).map(([k,v])=>`        "${k}" to "${v}",`).join('\n')}
    )
}
`);console.log(Object.keys(IC).join(' '));
