package gr.fourthway.brainlink2;

import android.app.AlertDialog;
import android.text.InputType;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.function.Consumer;

/** SettingsPane 82–102, 229–249; AiAnalyzer 56–112, 351–537. */
final class AiDialogs {
    static LinearLayout settingsCard(MainActivity host) {
        Ui ui = host.ui;
        AiStore ai = new AiStore(host);
        LinearLayout aiCard = ui.card();
        aiCard.addView(ui.section(Texts.AI_SETTINGS_TITLE.toString()));
        ui.add(aiCard, ui.text(Texts.AI_SETTINGS_EXPLANATION.toString(),
            13f, Ui.MUTED), 4);
        TextView aiStatusText = ui.text("", 13.5f, Ui.TEXT);
        ui.add(aiCard, aiStatusText, 8);
        ui.add(aiCard, ui.button(Texts.AI_CONFIGURE.toString(),
            Ui.PRIMARY, v -> showSettingsDialog(host)), 12);
        status(ai, aiStatusText);
        return aiCard;
    }

    private static void status(AiStore ai, TextView aiStatusText) {
        boolean local = Ai.isPrivateNetworkUrl(ai.apiUrl());
        if (ai.hasApiKey()) {
            aiStatusText.setText(Texts.AI_READY_KEY.toString() + ai.maskedKey()
                + Texts.AI_KEYSTORE.toString()
                + "\n" + Texts.AI_MODEL.toString() + ai.modelSummary());
            aiStatusText.setTextColor(Ui.SAGE);
        } else if (local) {
            aiStatusText.setText(Texts.AI_READY_LOCAL_LAN.toString()
                + Ai.endpointHostLabel(ai.apiUrl())
                + "\n" + Texts.AI_MODEL.toString() + ai.modelSummary());
            aiStatusText.setTextColor(Ui.SAGE);
        } else {
            aiStatusText.setText(Texts.AI_NO_KEY_HINT.toString());
            aiStatusText.setTextColor(Ui.MUTED);
        }
    }

    static void consent(MainActivity host, AiStore cfg, AiStore.Request request, Runnable onProceed) {
        String urlErr = Ai.validateEndpointUrl(request.url);
        if (urlErr != null) {
            toast(host, urlErr);
            showSettingsDialog(host);
            return;
        }
        boolean unencrypted = Ai.unencryptedLan(request.url);
        if (!unencrypted && cfg.hasConsentFor(request.url)) {
            onProceed.run();
            return;
        }
        final Ui ui = host.ui;
        LinearLayout box = ui.column();
        box.setPadding(ui.dp(20), ui.dp(18), ui.dp(20), ui.dp(18));
        box.setBackground(ui.gradientBox(Ui.SURFACE_TOP, Ui.SURFACE, Ui.BORDER_HIGHLIGHT, 16));
        box.addView(ui.serif(Texts.AI_CONSENT_TITLE.toString(), 18.5f, Ui.TEXT));

        String destination = Ai.endpointHostLabel(request.url);
        boolean local = Ai.isPrivateNetworkUrl(request.url);
        String destLine = local
            ? Texts.AI_DESTINATION_LOCAL_NETWORK.toString() + destination
            : Texts.AI_DESTINATION_PROVIDER_YOU_CHOSE.toString() + destination;
        ui.add(box, ui.bold(destLine, 13.5f, Ui.GOLD), 10);
        ui.add(box, ui.text(request.url, 11.5f, Ui.DIM), 2);
        if (unencrypted) ui.add(box, ui.bold(Texts.AI_LAN_WARNING.toString(), 13f, Ui.GOLD), 10);

        ui.add(box, ui.text(Texts.AI_CONSENT_DISCLOSURE.toString(),
            13f, Ui.TEXT), 10);

        final AlertDialog dlg = new AlertDialog.Builder(host).setView(box).create();
        ui.add(box, ui.equalRow(
            ui.button(Texts.CANCEL.toString(), Ui.NEUTRAL, v -> dlg.dismiss()),
            ui.button(Texts.AI_SEND_NOW.toString(), Ui.PRIMARY, v -> {
                if (!unencrypted) cfg.recordConsentFor(request.url);
                dlg.dismiss();
                onProceed.run();
            })
        ), 16);
        ui.show(dlg);
    }

    static void showSettingsDialog(final MainActivity host) {
        final Ui ui = host.ui;
        final AiStore cfg = new AiStore(host);
        ScrollView scroll = new ScrollView(host);
        LinearLayout content = ui.column();
        content.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(18));
        content.setBackground(ui.box(Ui.BG, Ui.BORDER, 14));

        content.addView(ui.serif(Texts.AI_CONFIG_TITLE.toString(), 20, Ui.TEXT));
        ui.add(content, ui.text(Texts.AI_CONFIG_PRIVACY.toString(),
            12.5f, Ui.MUTED), 6);

        ui.add(content, ui.section(Texts.AI_API_KEY_OPTIONAL_ON_LOCAL_LAN.toString()), 16);
        final boolean hadSavedKey = cfg.hasApiKey();
        final boolean[] pendingClearKey = { false };
        final TextView savedKeyBadge = ui.text(
            hadSavedKey
                ? (Texts.AI_SAVED_KEY_FOR.toString()
                    + Ai.endpointHostLabel(cfg.apiUrl()) + ": " + cfg.maskedKey()
                    + Texts.AI_KEYSTORE.toString())
                : Texts.AI_NO_API_KEY_STORED_FOR_THIS_ENDPOINT.toString(),
            12.5f, hadSavedKey ? Ui.SAGE : Ui.MUTED);
        ui.add(content, savedKeyBadge, 6);

        final EditText keyInput = ui.input(
            hadSavedKey
                ? Texts.AI_REPLACE_KEY_HINT.toString()
                : "sk-or-v1-…",
            false);
        // Strictly password mode with suggestions & keyboard personalized learning disabled so the IME never learns the secret.
        keyInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        keyInput.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_ACTION_DONE);
        keyInput.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        keyInput.setSaveEnabled(false);
        keyInput.setText("");
        ui.add(content, keyInput, 6);

        final boolean[] visible = {false};
        final Button toggleVis = ui.button(Texts.AI_SHOW.toString(), Ui.NEUTRAL, v -> {
            visible[0] = !visible[0];
            keyInput.setInputType(visible[0]
                ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
                : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
            keyInput.setSelection(keyInput.getText().length());
            ((Button) v).setText(visible[0] ? Texts.AI_HIDE.toString() : Texts.AI_SHOW.toString());
        });
        toggleVis.setTextSize(13);
        toggleVis.setMinHeight(ui.dp(38));
        toggleVis.setMinimumHeight(ui.dp(38));

        if (hadSavedKey) {
            final Button clearBtn = ui.button(Texts.AI_CLEAR_KEY.toString(), Ui.DANGER, v -> {
                pendingClearKey[0] = true;
                keyInput.setText("");
                keyInput.setHint("sk-or-v1-…");
                savedKeyBadge.setText(Texts.AI_KEY_WILL_BE_REMOVED_ON_SAVE.toString());
                savedKeyBadge.setTextColor(Ui.TERRACOTTA);
            });
            clearBtn.setTextSize(13);
            clearBtn.setMinHeight(ui.dp(38));
            clearBtn.setMinimumHeight(ui.dp(38));
            ui.add(content, ui.equalRow(toggleVis, clearBtn), 6);
        } else {
            ui.add(content, toggleVis, 6);
        }

        ui.add(content, ui.section(Texts.AI_MODEL_TITLE.toString()), 16);
        final EditText modelInput = ui.input(Ai.DEFAULT_MODEL, false);
        modelInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        modelInput.setText(cfg.model());

        ui.add(content, choices(host,Ai.PRESET_LABELS,Ai.PRESET_MODELS,cfg.model(),modelInput::setText),8);
        ui.add(content, modelInput, 8);

        ui.add(content, ui.section(Texts.AI_REASONING_EFFORT.toString()), 16);
        final String[] selectedEffort = { cfg.reasoningEffort() };
        ui.add(content, choices(host,Ai.EFFORT_LABELS,Ai.EFFORT_VALUES,selectedEffort[0],v -> selectedEffort[0] = v),8);

        ui.add(content, ui.section(Texts.AI_API_ENDPOINT.toString()), 16);
        final EditText urlInput = ui.input(Ai.DEFAULT_URL, false);
        urlInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        urlInput.setText(cfg.apiUrl());
        ui.add(content, urlInput, 8);
        ui.add(content, ui.text(Texts.AI_ENDPOINT_HINT.toString(),
            11.5f, Ui.DIM), 4);

        ui.add(content, ui.section(Texts.AI_STANDARD_ANALYSIS_PROMPT.toString()), 16);
        final EditText promptInput = ui.input("", true);
        promptInput.setMinLines(6);
        promptInput.setMaxLines(12);
        promptInput.setTextSize(13.5f);
        promptInput.setText(cfg.systemPrompt());
        ui.add(content, promptInput, 8);
        Button resetPrompt = ui.button(Texts.AI_RESET_DEFAULT_PROMPT.toString(), Ui.OUTLINE,
            v -> promptInput.setText(Ai.DEFAULT_PROMPT));
        resetPrompt.setTextSize(13);
        resetPrompt.setMinHeight(ui.dp(38));
        resetPrompt.setMinimumHeight(ui.dp(38));
        ui.add(content, resetPrompt, 6);

        final AlertDialog dialog = new AlertDialog.Builder(host).setView(scroll).create();
        ui.add(content, ui.equalRow(
            ui.button(Texts.SAVE.toString(), Ui.PRIMARY, v -> {
                String enteredUrl = urlInput.getText().toString().trim();
                String urlErr = Ai.validateEndpointUrl(enteredUrl);
                if (urlErr != null) {
                    urlInput.setError(urlErr);
                    urlInput.requestFocus();
                    return;
                }
                String typedKey = keyInput.getText().toString().trim();
                boolean shouldClear = pendingClearKey[0] && typedKey.isEmpty();
                Ai.KeySavePlan saveRes = cfg.save(
                    enteredUrl,
                    typedKey.isEmpty() ? null : typedKey,
                    shouldClear,
                    modelInput.getText().toString(),
                    selectedEffort[0],
                    promptInput.getText().toString()
                );
                if (saveRes == null || !saveRes.ok) {
                    String errMsg = saveRes != null && saveRes.errorMessage != null ? saveRes.errorMessage
                        : Texts.AI_SECURE_KEY_SAVE_FAILED.toString();
                    keyInput.setError(errMsg);
                    keyInput.requestFocus();
                    toast(host, errMsg);
                    return;
                }
                dialog.dismiss();
                if (saveRes.keyClearedForOriginChange) {
                    toast(host, Texts.AI_ORIGIN_CHANGED.toString());
                } else {
                    toast(host, Texts.AI_CONFIG_SAVED.toString());
                }
                host.aiSettingsChanged();
            }),
            ui.button(Texts.CLOSE.toString(), Ui.NEUTRAL, v -> dialog.dismiss())
        ), 18);
        scroll.addView(content);
        ui.show(dialog);
    }
    private static FlowLayout choices(MainActivity host, String[] labels, String[] values, String current, Consumer<String> select) {
        Ui ui = host.ui;
        FlowLayout row = new FlowLayout(host,ui.dp(8),ui.dp(8));
        for (int i = 0; i < labels.length; i++) {
            String value = values[i];
            TextView chip = ui.chip(labels[i]);
            ui.setChip(chip,value.equals(current));
            chip.setOnClickListener(v -> {
                select.accept(value);
                for (int j = 0; j < row.getChildCount(); j++) ui.setChip((TextView)row.getChildAt(j),row.getChildAt(j)==chip);
            });
            row.addView(chip);
        }
        return row;
    }

    static void toast(MainActivity host, String msg) { Toast.makeText(host,msg,Toast.LENGTH_LONG).show(); }
}
