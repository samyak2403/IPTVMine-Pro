package com.samyak.iptvminepro.ui.screens.settings

import com.samyak.iptvminepro.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun LegalDocumentScreen(docType: String) {
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(scrollState)
            .padding(24.dp)
    ) {
        when (docType) {
            "privacy" -> PrivacyPolicyContent()
            "terms" -> TermsAndConditionsContent()
            "disclaimer" -> DisclaimerContent()
            else -> GeneralLegalContent()
        }
        Spacer(modifier = Modifier.height(32.dp))
    }
}

@Composable
fun PrivacyPolicyContent() {
    val i18nContext = androidx.compose.ui.platform.LocalContext.current
    DocumentTitle(text = i18nContext.getString(R.string.setting_privacy_policy))
    DocumentSubTitle(text = i18nContext.getString(R.string.legal_last_updated, java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG, i18nContext.resources.configuration.locales[0]).format(java.util.GregorianCalendar(2026, java.util.Calendar.JUNE, 14).time)))
    
    DocumentParagraph(
        text = i18nContext.getString(R.string.i18n_at_iptvmine_pro_we_prioritize_the_privacy_of_our)
    )

    DocumentSectionHeader(text = i18nContext.getString(R.string.i18n_1_information_we_collect))
    DocumentParagraph(
        text = i18nContext.getString(R.string.i18n_we_do_not_require_users_to_create_an_account)
    )

    DocumentSectionHeader(text = i18nContext.getString(R.string.i18n_2_how_we_use_information))
    DocumentParagraph(
        text = i18nContext.getString(R.string.i18n_any_local_data_collected_by_the_application_is_utilized)
    )
    DocumentBulletPoint(text = i18nContext.getString(R.string.i18n_maintaining_your_customized_provider_list_and_channel_playlist_mapping))
    DocumentBulletPoint(text = i18nContext.getString(R.string.i18n_enabling_the_watch_history_features_allowing_you_to_resume))
    DocumentBulletPoint(text = i18nContext.getString(R.string.i18n_caching_temporary_stream_metadata_for_extensions_and_search_functionality))

    DocumentSectionHeader(text = i18nContext.getString(R.string.i18n_3_third_party_services))
    DocumentParagraph(
        text = i18nContext.getString(R.string.i18n_the_app_allows_you_to_integrate_third_party_iptv)
    )

    DocumentSectionHeader(text = i18nContext.getString(R.string.i18n_4_security_of_data))
    DocumentParagraph(
        text = i18nContext.getString(R.string.i18n_since_all_data_remains_on_your_local_device_the)
    )
}

@Composable
fun TermsAndConditionsContent() {
    val i18nContext = androidx.compose.ui.platform.LocalContext.current
    DocumentTitle(text = i18nContext.getString(R.string.setting_terms_conditions))
    DocumentSubTitle(text = i18nContext.getString(R.string.legal_last_updated, java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG, i18nContext.resources.configuration.locales[0]).format(java.util.GregorianCalendar(2026, java.util.Calendar.JUNE, 14).time)))

    DocumentParagraph(
        text = i18nContext.getString(R.string.i18n_please_read_these_terms_conditions_carefully_before_using_the)
    )

    DocumentSectionHeader(text = i18nContext.getString(R.string.i18n_1_acceptance_of_terms))
    DocumentParagraph(
        text = i18nContext.getString(R.string.i18n_by_accessing_and_using_this_application_you_accept_and)
    )

    DocumentSectionHeader(text = i18nContext.getString(R.string.i18n_2_use_license))
    DocumentParagraph(
        text = i18nContext.getString(R.string.i18n_iptvmine_pro_grants_you_a_limited_non_exclusive_non)
    )

    DocumentSectionHeader(text = i18nContext.getString(R.string.i18n_3_user_conduct_and_content))
    DocumentParagraph(
        text = i18nContext.getString(R.string.i18n_you_agree_to_use_the_application_only_for_lawful)
    )

    DocumentSectionHeader(text = i18nContext.getString(R.string.i18n_4_intellectual_property))
    DocumentParagraph(
        text = i18nContext.getString(R.string.i18n_the_application_structure_ui_assets_logos_and_custom_code)
    )

    DocumentSectionHeader(text = i18nContext.getString(R.string.i18n_5_termination))
    DocumentParagraph(
        text = i18nContext.getString(R.string.i18n_we_reserve_the_right_without_notice_and_in_our)
    )
}

@Composable
fun DisclaimerContent() {
    val i18nContext = androidx.compose.ui.platform.LocalContext.current
    DocumentTitle(text = i18nContext.getString(R.string.setting_disclaimer))
    DocumentSubTitle(text = i18nContext.getString(R.string.legal_last_updated, java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG, i18nContext.resources.configuration.locales[0]).format(java.util.GregorianCalendar(2026, java.util.Calendar.JUNE, 14).time)))

    DocumentParagraph(
        text = i18nContext.getString(R.string.i18n_the_information_and_services_provided_by_the_iptvmine_pro)
    )

    DocumentSectionHeader(text = i18nContext.getString(R.string.i18n_1_general_information_only))
    DocumentParagraph(
        text = i18nContext.getString(R.string.i18n_iptvmine_pro_is_a_media_player_shell_designed_to)
    )

    DocumentSectionHeader(text = i18nContext.getString(R.string.i18n_2_playlist_and_content_responsibility))
    DocumentParagraph(
        text = i18nContext.getString(R.string.i18n_users_are_entirely_responsible_for_the_validity_legality_and)
    )

    DocumentSectionHeader(text = i18nContext.getString(R.string.i18n_3_limitation_of_liability))
    DocumentParagraph(
        text = i18nContext.getString(R.string.i18n_under_no_circumstances_shall_iptvmine_pro_its_developers_or)
    )

    DocumentSectionHeader(text = i18nContext.getString(R.string.i18n_4_no_warranties))
    DocumentParagraph(
        text = i18nContext.getString(R.string.i18n_we_make_no_representations_or_warranties_of_any_kind)
    )
}

@Composable
fun GeneralLegalContent() {
    val i18nContext = androidx.compose.ui.platform.LocalContext.current
    DocumentTitle(text = i18nContext.getString(R.string.i18n_legal_information))
    DocumentParagraph(
        text = i18nContext.getString(R.string.i18n_please_select_one_of_the_legal_policy_documents_from)
    )
}

@Composable
fun DocumentTitle(text: String) {
    Text(
        text = text,
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}

@Composable
fun DocumentSubTitle(text: String) {
    Text(
        text = text,
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
        modifier = Modifier.padding(bottom = 24.dp)
    )
}

@Composable
fun DocumentSectionHeader(text: String) {
    Text(
        text = text,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp)
    )
}

@Composable
fun DocumentParagraph(text: String) {
    Text(
        text = text,
        fontSize = 14.sp,
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
        lineHeight = 22.sp,
        modifier = Modifier.padding(bottom = 12.dp)
    )
}

@Composable
fun DocumentBulletPoint(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, bottom = 6.dp)
    ) {
        Text(
            text = "• ",
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = text,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
            lineHeight = 22.sp
        )
    }
}
