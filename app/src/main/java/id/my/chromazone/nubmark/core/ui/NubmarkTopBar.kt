package id.my.chromazone.nubmark.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.ui.theme.NubmarkTheme

/** Header shared by every screen. Grows past 64dp so large font scales are not clipped. */
@Composable
internal fun NubmarkTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    backEnabled: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopBarRow(modifier, hasBack = onBack != null) {
        if (onBack != null) {
            IconButton(onClick = onBack, enabled = backEnabled) {
                Icon(painterResource(R.drawable.ic_collection_back), stringResource(R.string.form_back))
            }
            Spacer(Modifier.width(4.dp))
        }
        Text(
            title,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp).semantics { heading() },
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
            ),
        )
        actions()
    }
}

/** Home variant: brand mark and two-tone wordmark in place of a plain title. */
@Composable
internal fun NubmarkBrandTopBar(
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val name = stringResource(R.string.app_name)
    TopBarRow(modifier, hasBack = false) {
        Box(
            Modifier.size(40.dp).background(colors.primaryContainer, MaterialTheme.shapes.small),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_brand_mark),
                contentDescription = null,
                modifier = Modifier.size(26.dp),
                tint = colors.primary,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            buildAnnotatedString {
                // One node, so screen readers and tests still see the full name.
                append(name)
                addStyle(SpanStyle(color = colors.primary), name.length - 4, name.length)
            },
            modifier = Modifier.weight(1f).padding(vertical = 8.dp).semantics { heading() },
            color = colors.onSurface,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.03).em,
            ),
        )
        actions()
    }
}

@Composable
internal fun TopBarAddButton(description: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary),
    ) {
        Icon(painterResource(R.drawable.ic_collection_plus), description)
    }
}

@Composable
private fun TopBarRow(modifier: Modifier, hasBack: Boolean, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = if (hasBack) 4.dp else 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, fontScale = 2f)
@Composable
private fun NubmarkTopBarPreview() {
    NubmarkTheme {
        Column {
            NubmarkBrandTopBar { TopBarAddButton("Add") {} }
            NubmarkTopBar("Collection") { TopBarAddButton("Add") {} }
            NubmarkTopBar("Local backup", onBack = {})
        }
    }
}
