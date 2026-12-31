package com.negovia.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.negovia.app.R
import com.negovia.app.data.CategoryRepository
import com.negovia.app.data.db.CategoryUse
import com.negovia.app.data.db.MovementType
import com.negovia.app.domain.AppException
import com.negovia.app.domain.ErrorCode
import com.negovia.app.i18n.categoryName
import com.negovia.app.ui.common.BaseViewModel
import com.negovia.app.ui.common.Divider
import com.negovia.app.ui.common.FormColumn
import com.negovia.app.ui.common.IconBtn
import com.negovia.app.ui.common.LinkButton
import com.negovia.app.ui.common.LoadingState
import com.negovia.app.ui.common.MenuRow
import com.negovia.app.ui.common.Messages
import com.negovia.app.ui.common.NField
import com.negovia.app.ui.common.NIcons
import com.negovia.app.ui.common.NScreen
import com.negovia.app.ui.common.PickSheet
import com.negovia.app.ui.common.PillButton
import com.negovia.app.ui.common.PrimaryButton
import com.negovia.app.ui.common.SectionTitle
import com.negovia.app.ui.common.Segmented
import com.negovia.app.ui.common.Sheet
import com.negovia.app.ui.common.textRes
import com.negovia.app.ui.theme.N
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

val CategoryColors = listOf(
    R.string.color_blue to 0xFF0B69B7, R.string.color_green to 0xFF1F7A4D, R.string.color_yellow to 0xFFE0A100,
    R.string.color_orange to 0xFFC2500F, R.string.color_red to 0xFFB3261E, R.string.color_purple to 0xFF6B3FA0, R.string.color_gray to 0xFF5B6B7A,
).map { it.first to it.second.toInt() }

@HiltViewModel
class CategoriesViewModel @Inject constructor(private val repo: CategoryRepository, messages: Messages) : BaseViewModel(messages) {
    val list = repo.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    var error by mutableStateOf<ErrorCode?>(null)

    fun save(id: Long?, type: MovementType, name: String, color: Int, icon: String?, onSaved: (Long) -> Unit) = launch {
        try { onSaved(repo.save(id, type, name, color, icon)) } catch (e: AppException) { error = e.code }
    }
    fun move(id: Long, delta: Int) = launch { repo.move(id, delta) }
    fun delete(id: Long, moveTo: Long?, done: () -> Unit) = launch { repo.delete(id, moveTo); messages.show(R.string.cat_deleted); done() }
    fun archive(id: Long, archived: Boolean, done: () -> Unit) = launch { repo.setArchived(id, archived); if (archived) messages.show(R.string.cat_archived_done); done() }
}

@Composable
fun CategoriesScreen(income: Boolean, onBack: () -> Unit, vm: CategoriesViewModel = hiltViewModel()) {
    val list by vm.list.collectAsStateWithLifecycle()
    var type by rememberSaveable { mutableStateOf(if (income) MovementType.INCOME else MovementType.EXPENSE) }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) } // 0 = nueva
    var removing by rememberSaveable { mutableStateOf<Long?>(null) }
    var moving by rememberSaveable { mutableStateOf<Long?>(null) }
    val res = LocalResources.current
    NScreen(stringResource(R.string.categories), onBack, actions = {
        PillButton(stringResource(R.string.new_f), { vm.error = null; editing = 0 }, icon = NIcons.Plus)
    }) {
        FormColumn {
            Segmented(listOf(MovementType.EXPENSE to stringResource(R.string.expenses), MovementType.INCOME to stringResource(R.string.income_plural)), type, { type = it })
            val all = list?.filter { it.category.type == type }
            if (all == null) { LoadingState(); return@FormColumn }
            val active = all.filter { !it.category.archived }
            Column {
                active.forEachIndexed { i, c ->
                    CategoryRow(c, first = i == 0, last = i == active.lastIndex, { vm.move(c.category.id, -1) }, { vm.move(c.category.id, 1) }) { vm.error = null; editing = c.category.id }
                }
            }
            val archived = all.filter { it.category.archived }
            if (archived.isNotEmpty()) Column {
                SectionTitle(stringResource(R.string.archived_f))
                archived.forEach { c ->
                    Row(Modifier.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(res.categoryName(c.category), Modifier.weight(1f), color = N.colors.textSoft)
                        LinkButton(stringResource(R.string.restore), { vm.archive(c.category.id, false) {} })
                    }
                    Divider()
                }
            }
        }
    }
    val current = list?.firstOrNull { it.category.id == editing }
    if (editing != null) {
        CategorySheet(
            type, current, vm.error, { vm.error = null }, { editing = null },
            onSave = { name, color, icon -> vm.save(current?.category?.id, type, name, color, icon) { editing = null } },
            onDelete = if (current == null || current.category.isDefault) null else ({
                if (current.uses == 0) vm.delete(current.category.id, null) { editing = null } else { removing = current.category.id; editing = null }
            }),
        )
    }
    removing?.let { id ->
        val c = list?.firstOrNull { it.category.id == id } ?: return@let
        Sheet({ removing = null }, stringResource(R.string.cat_in_use_title, res.categoryName(c.category))) {
            Text(pluralStringResource(R.plurals.cat_in_use_body, c.uses, c.uses), color = N.colors.textSoft)
            Column {
                MenuRow(NIcons.Swap, stringResource(R.string.cat_move), { moving = id; removing = null })
                MenuRow(NIcons.Box, stringResource(R.string.cat_archive), { vm.archive(id, true) { removing = null } })
            }
        }
    }
    moving?.let { id ->
        val options = list.orEmpty().filter { it.category.type == type && it.category.id != id && !it.category.archived }.map { it.category.id to res.categoryName(it.category) }
        PickSheet(stringResource(R.string.cat_move_to), options, null, { to -> vm.delete(id, to) {} }, { moving = null })
    }
}

@Composable
private fun CategoryRow(c: CategoryUse, first: Boolean, last: Boolean, onUp: () -> Unit, onDown: () -> Unit, onEdit: () -> Unit) {
    val name = LocalResources.current.categoryName(c.category)
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = stringResource(R.string.edit), onClick = onEdit).heightIn(min = 56.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            CategoryMark(c.category.color, c.category.icon)
            Column(Modifier.weight(1f)) {
                Text(name, fontWeight = FontWeight.SemiBold)
                Text(if (c.uses == 0) stringResource(R.string.unused) else pluralStringResource(R.plurals.n_movements, c.uses, c.uses), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
            }
        }
        IconBtn(NIcons.Up, stringResource(R.string.a11y_move_up, name), onUp, tint = N.colors.action, enabled = !first)
        IconBtn(NIcons.Down, stringResource(R.string.a11y_move_down, name), onDown, tint = N.colors.action, enabled = !last)
    }
    Divider()
}

/** Color e ícono de una categoría. Siempre va junto a su nombre. */
@Composable
fun CategoryMark(color: Int, icon: String?, size: Int = 32) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(10.dp)).background(Color(color)), Alignment.Center) {
        NIcons.categories[icon]?.let { Icon(it, null, Modifier.size((size * 0.58f).dp), tint = Color.White) }
    }
}

@Composable
fun CategorySheet(
    type: MovementType, current: CategoryUse?, error: ErrorCode?, onType: () -> Unit, onDismiss: () -> Unit,
    onSave: (String, Int, String?) -> Unit, onDelete: (() -> Unit)?,
) {
    val res = LocalResources.current
    var name by rememberSaveable { mutableStateOf(current?.let { res.categoryName(it.category) }.orEmpty()) }
    var color by rememberSaveable { mutableIntStateOf(current?.category?.color ?: CategoryColors.first().second) }
    var icon by rememberSaveable { mutableStateOf(current?.category?.icon) }
    val income = type == MovementType.INCOME
    Sheet(onDismiss, stringResource(if (current != null) R.string.cat_edit else if (income) R.string.cat_new_income else R.string.cat_new_expense)) {
        NField(
            stringResource(R.string.name), name, { name = it; onType() }, max = CategoryRepository.MAX_NAME, caps = KeyboardCapitalization.Sentences,
            placeholder = stringResource(if (income) R.string.cat_example_income else R.string.cat_example_expense), error = error?.let { stringResource(it.textRes) },
        )
        Text(stringResource(R.string.color), style = MaterialTheme.typography.titleSmall)
        FlowRow {
            CategoryColors.forEach { (label, value) ->
                val text = stringResource(label)
                Box(Modifier.size(48.dp).clip(CircleShape).selectable(color == value, role = Role.RadioButton) { color = value }.semantics { contentDescription = text }, Alignment.Center) {
                    Box(Modifier.size(40.dp).border(if (color == value) 3.dp else 0.dp, if (color == value) N.colors.text else Color.Transparent, CircleShape).padding(6.dp).clip(CircleShape).background(Color(value)))
                }
            }
        }
        Text(stringResource(R.string.icon_optional), style = MaterialTheme.typography.titleSmall)
        FlowRow {
            NIcons.categories.entries.forEachIndexed { i, (key, vector) ->
                val text = stringResource(R.string.a11y_icon_n, i + 1)
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(if (icon == key) N.colors.band else Color.Transparent)
                        .selectable(icon == key, role = Role.RadioButton) { icon = if (icon == key) null else key }.semantics { contentDescription = text },
                    Alignment.Center,
                ) { Icon(vector, null, Modifier.size(22.dp), tint = if (icon == key) N.colors.onBand else N.colors.textSoft) }
            }
        }
        PrimaryButton(stringResource(if (current != null) R.string.save_changes else R.string.cat_create), { onSave(name, color, icon) })
        if (onDelete != null) LinkButton(stringResource(R.string.delete), onDelete, color = N.colors.danger, icon = NIcons.Delete)
        else if (current != null) Text(stringResource(R.string.err_category_protected), style = MaterialTheme.typography.bodySmall, color = N.colors.textSoft)
    }
}
