package com.supernova.launcher.mods.integration

import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.updatePadding
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.divider.MaterialDivider
import com.supernova.launcher.R
import com.supernova.launcher.mods.GifWidget
import com.supernova.launcher.ui.dp

internal class ModsListDialog(context: Context) {
    private val builder = MaterialAlertDialogBuilder(context)
    private val themed = builder.context

    enum class Action { EDIT, MOVE, REPLACE, REMOVE }

    data class Row(
        val gif: GifWidget, val name: String, val page: String, val canEdit: Boolean, val needsPlacement: Boolean
    )

    fun show(
        enabled: Boolean, rows: List<Row>, setEnabled: (Boolean) -> Unit,
        add: () -> Unit, onAction: (Action, GifWidget) -> Unit
    ): AlertDialog {
        this.enabled = enabled
        val content = LinearLayout(themed).apply {
            orientation = LinearLayout.VERTICAL
            updatePadding(left = context.dp(SIDE_DP), right = context.dp(SIDE_DP), bottom = context.dp(GAP_DP))
            val addButton = MaterialButton(
                themed, null, com.google.android.material.R.attr.materialButtonOutlinedStyle
            ).apply {
                setText(R.string.mods_add_gif)
                setIconResource(R.drawable.ic_menu_add)
                isEnabled = enabled
                setOnClickListener { add() }
            }
            addView(SwitchCompat(themed).apply {
                setText(R.string.mods_turn_on)
                minHeight = context.dp(ROW_HEIGHT_DP)
                isChecked = enabled
                setOnCheckedChangeListener { _, checked ->
                    this@ModsListDialog.enabled = checked
                    addButton.isEnabled = checked
                    setEnabled(checked)
                }
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            addView(MaterialDivider(themed))
            addView(TextView(themed).apply {
                setTextAppearance(android.R.style.TextAppearance_Material_Body2)
                setText(R.string.mods_gif_list)
                updatePadding(top = context.dp(HEADER_TOP_DP), bottom = context.dp(HEADER_BOTTOM_DP))
            })
            rows.forEach { addView(itemRow(it, onAction)) }
            addView(addButton, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = context.dp(GAP_DP)
            })
        }
        return builder
            .setTitle(R.string.mods_title)
            .setView(ScrollView(themed).apply { addView(content) })
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private var enabled = true

    private fun itemRow(item: Row, onAction: (Action, GifWidget) -> Unit): LinearLayout =
        LinearLayout(themed).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = context.dp(ROW_HEIGHT_DP)
            addView(ImageView(themed).apply {
                setImageResource(R.drawable.tab_glyph_image)
                importantForAccessibility = ImageView.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(context.dp(ICON_DP), context.dp(ICON_DP)).apply {
                marginEnd = context.dp(ICON_MARGIN_DP)
            })
            addView(LinearLayout(themed).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(themed).apply {
                    setTextAppearance(android.R.style.TextAppearance_Material_Body2)
                    text = item.name
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                addView(TextView(themed).apply {
                    setTextAppearance(android.R.style.TextAppearance_Material_Caption)
                    text = if (item.needsPlacement) {
                        context.getString(R.string.mods_page_blocked, item.page)
                    } else item.page
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(ImageButton(themed, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
                setImageResource(R.drawable.ic_more_vert)
                contentDescription = context.getString(R.string.mods_gif_actions, item.name)
                setOnClickListener { openMenu(this, item, onAction) }
            }, LinearLayout.LayoutParams(context.dp(MENU_DP), context.dp(MENU_DP)))
        }

    private fun openMenu(button: ImageButton, item: Row, onAction: (Action, GifWidget) -> Unit) {
        PopupMenu(themed, button).apply {
            menu.add(R.string.mods_edit_gif).apply {
                isEnabled = enabled && item.canEdit
                setOnMenuItemClickListener { onAction(Action.EDIT, item.gif); true }
            }
            menu.add(R.string.mods_move_gif).apply {
                isEnabled = enabled
                setOnMenuItemClickListener { onAction(Action.MOVE, item.gif); true }
            }
            menu.add(R.string.mods_replace_gif).apply {
                isEnabled = enabled
                setOnMenuItemClickListener { onAction(Action.REPLACE, item.gif); true }
            }
            menu.add(R.string.mods_remove_gif).setOnMenuItemClickListener { onAction(Action.REMOVE, item.gif); true }
        }.show()
    }

    private companion object {
        const val SIDE_DP = 24
        const val GAP_DP = 8
        const val ROW_HEIGHT_DP = 56
        const val HEADER_TOP_DP = 16
        const val HEADER_BOTTOM_DP = 4
        const val ICON_DP = 24
        const val ICON_MARGIN_DP = 12
        const val MENU_DP = 48
    }
}
