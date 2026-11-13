package app.marumaru

import app.marumaru.res.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.marumaru.mihon.AppBar
import app.marumaru.mihon.PreferenceGroupHeader
import app.marumaru.mihon.secondaryItemAlpha
import kotlinx.coroutines.launch

/** Your AI models: as many as you like, any provider, several keys or models per provider. */
@Composable
fun AiSettingsScreen(vm: FeedViewModel) {
    Scaffold(
        topBar = { AppBar(title = stringResource(Res.string.ai_models), navigateUp = { vm.pop() }) },
        floatingActionButton = {
            androidx.compose.material3.ExtendedFloatingActionButton(
                text = { Text(stringResource(Res.string.add_model)) }, icon = { Icon(Ix.Add.vec(), null) }, onClick = { vm.push(Route.AiModel(null)) },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState())) {
            Text(
                stringResource(Res.string.use_your_own_api_keys_add_as_many_models),
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp).secondaryItemAlpha(),
            )
            // The phone's own model, where it has one: nothing to set up, nothing leaves the phone.
            if (vm.onDeviceAi) app.marumaru.mihon.TextPreferenceWidget(title = Ai.onDevice.title, subtitle = stringResource(Res.string.nothing_leaves_the_phone), icon = Ix.Magic.vec())
            OnDeviceModels(vm)
            if (vm.aiModels.isEmpty() && !vm.onDeviceAi) Text(stringResource(Res.string.no_models_yet), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).secondaryItemAlpha())
            vm.aiModels.forEach { c ->
                app.marumaru.mihon.TextPreferenceWidget(
                    title = c.title,
                    subtitle = c.subtitle + if (c.ready) "" else " · not set up",
                    icon = Ix.Magic.vec(),
                    onPreferenceClick = { vm.push(Route.AiModel(c.id)) },
                )
            }
        }
    }
}

/** Which model writes photo descriptions (✨ in the composer); a long-press on ✨ there picks another for once. */
@Composable
fun AltTextScreen(vm: FeedViewModel) {
    Scaffold(topBar = { AppBar(title = stringResource(Res.string.alt_text), navigateUp = { vm.pop() }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState())) {
            Text(
                "✨ next to a photo in the composer writes its description. A photo is sent to the model only when you tap ✨; long-press ✨ to use another model once.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp).secondaryItemAlpha(),
            )
            PreferenceGroupHeader(stringResource(Res.string.model))
            vm.readyAi.forEach { c ->
                Row(
                    Modifier.fillMaxWidth().selectable(vm.ai.id == c.id, role = Role.RadioButton) { vm.chooseAltTextModel(c.id) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(vm.ai.id == c.id, null)
                    Column(Modifier.padding(start = 16.dp)) {
                        Text(c.title)
                        Text(c.subtitle, style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
                    }
                }
            }
            app.marumaru.mihon.TextPreferenceWidget(
                title = if (vm.readyAi.isEmpty()) stringResource(Res.string.add_a_model) else stringResource(Res.string.manage_models),
                subtitle = stringResource(Res.string.pick_one_that_can_see_images),
                icon = Ix.Add.vec(),
                onPreferenceClick = { vm.push(Route.AiSettings) },
            )
        }
    }
}

/** Adding or editing one model: provider, optional name, address, key and model. */
@Composable
fun AiModelScreen(vm: FeedViewModel, id: String?) {
    val scope = rememberCoroutineScope()
    val saved = vm.aiModels.firstOrNull { it.id == id }
    var c by remember { mutableStateOf(saved ?: AiProvider.offered.first().let { p -> AiConfig(p, model = p.defaultModel) }) }
    var models by remember { mutableStateOf<List<String>?>(null) }
    var checking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var pick by remember { mutableStateOf(false) }
    var providers by remember { mutableStateOf(false) }
    Scaffold(topBar = { AppBar(title = if (saved == null) stringResource(Res.string.add_model) else c.title, navigateUp = { vm.pop() }) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box {
                OutlinedTextField(
                    c.provider.label, {}, readOnly = true, label = { Text(stringResource(Res.string.provider)) },
                    trailingIcon = { Icon(Ix.ChevronDown.vec(), null, Modifier.size(20.dp)) }, modifier = Modifier.fillMaxWidth(),
                )
                // The read-only field doesn't take taps itself; this layer opens the menu.
                Box(Modifier.matchParentSize().clickable(onClickLabel = stringResource(Res.string.choose_provider)) { providers = true })
                DropdownMenu(providers, { providers = false }) {
                    // A saved model of a provider no longer offered still shows its own provider here.
                    (AiProvider.offered + listOfNotNull(c.provider.takeIf { it.removed })).forEach { p ->
                        DropdownMenuItem(text = { Text(p.label) }, onClick = {
                            providers = false
                            if (p != c.provider) { c = c.copy(provider = p, model = p.defaultModel, baseUrl = ""); models = null; status = null }
                        })
                    }
                }
            }
            Text(c.provider.keyHint, style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
            OutlinedTextField(
                c.name, { c = c.copy(name = it) }, singleLine = true, label = { Text(stringResource(Res.string.name_optional)) },
                placeholder = { Text(stringResource(Res.string.e_g_work_key)) }, modifier = Modifier.fillMaxWidth(),
            )
            if (c.provider == AiProvider.Custom || c.provider == AiProvider.OpenCode) {
                OutlinedTextField(
                    c.baseUrl.ifBlank { c.provider.baseUrl }, { c = c.copy(baseUrl = it.trim()) }, singleLine = true,
                    label = { Text(stringResource(Res.string.base_url)) }, placeholder = { Text(stringResource(Res.string.https_example_com_v1)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth(),
                )
            }
            OutlinedTextField(
                c.apiKey, { c = c.copy(apiKey = it.trim()) }, singleLine = true, label = { Text(stringResource(Res.string.api_key)) },
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            Box {
                OutlinedTextField(c.model, { c = c.copy(model = it.trim()) }, singleLine = true, label = { Text(stringResource(Res.string.model)) }, modifier = Modifier.fillMaxWidth())
                DropdownMenu(pick && !models.isNullOrEmpty(), { pick = false }, Modifier.heightIn(max = 400.dp)) {
                    models.orEmpty().forEach { m -> DropdownMenuItem(text = { Text(m) }, onClick = { c = c.copy(model = m); pick = false }) }
                }
            }
            OutlinedButton(
                enabled = c.apiKey.isNotBlank() && c.endpoint.isNotBlank() && !checking,
                onClick = {
                    checking = true; status = null
                    scope.launch {
                        runCatching { vm.listAiModels(c) }
                            .onSuccess { models = it; pick = true; status = "Key works · ${it.size} models" }
                            .onFailure { status = "Couldn't connect: ${it.friendly}" }
                        checking = false
                    }
                },
            ) { if (checking) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text(stringResource(Res.string.check_key)) }
            status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = c.ready && c != saved, onClick = { vm.saveAi(c); vm.pop() }, modifier = Modifier.weight(1f)) { Text(stringResource(Res.string.save)) }
                if (saved != null) OutlinedButton(onClick = { vm.deleteAi(saved.id); vm.pop() }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(Res.string.delete), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

/**
 * The language model that reads posts on this device (for For you and plain-word filters): the phone's own where it has
 * one, else an open model to download. Test measures CPU and battery per post and shows what it writes.
 */
@Composable
private fun OnDeviceModels(vm: FeedViewModel) {
    PreferenceGroupHeader(stringResource(Res.string.reads_posts))
    Text(stringResource(Res.string.reads_posts_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp).secondaryItemAlpha())
    val inUse = Understand.model?.name
    Text(stringResource(Res.string.model_in_use, inUse ?: stringResource(Res.string.none)), modifier = Modifier.padding(16.dp))
    if (OpenModels.runs) OpenModels.all.forEach { e ->
        val have = OpenModels.downloaded(e)
        val progress = vm.modelDownloads[e.id]
        Row(
            Modifier.fillMaxWidth().selectable(vm.openModel.id == e.id && have, enabled = have, role = Role.RadioButton) { vm.chooseModel(e) }.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(vm.openModel.id == e.id && have, null, enabled = have)
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(e.name)
                Text(stringResource(Res.string.mb, (e.bytes / 1_000_000).toString(), (e.license).toString()), style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
                if (progress != null) androidx.compose.material3.LinearProgressIndicator({ progress }, Modifier.fillMaxWidth().padding(top = 4.dp))
            }
            when {
                progress != null -> {}
                have -> TextButton({ vm.deleteModel(e) }) { Text(stringResource(Res.string.delete)) }
                else -> TextButton({ vm.downloadModel(e) }) { Text(stringResource(Res.string.download)) }
            }
        }
    }
    if (inUse != null) TextButton({ vm.testModel() }, enabled = !vm.modelTesting, modifier = Modifier.padding(horizontal = 8.dp)) {
        Text(stringResource(if (vm.modelTesting) Res.string.testing else Res.string.test))
    }
    vm.modelTest?.let { r ->
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(Res.string.model_test_result, r.model, r.cpuSecondsPerPost.tenths(), r.secondsPerPost.tenths()))
            r.mAhPer100?.let { Text(stringResource(Res.string.model_test_battery, it.tenths())) }
            r.samples.forEach { (post, about) ->
                Text(post, style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
                Text(about ?: "—", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 6.dp))
            }
        }
    }
}

private fun Double.tenths() = (kotlin.math.round(this * 10) / 10).toString()
