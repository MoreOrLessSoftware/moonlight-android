package com.limelight.preferences;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.util.AttributeSet;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.Toast;

import com.limelight.R;
import com.limelight.utils.InputDialogs;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

// A list setting with a Custom button in its dialog for entering a value that isn't
// in the list, or an Edit list button instead when the list can be edited. A custom value
// is shown as its own entry, so it shows as the summary.
public abstract class CustomValueListPreference extends HelpListPreference {
    // The value of the entry added for a custom value, if there is one
    private String customEntryValue;

    // The name of a first entry, with an empty value, for not setting this at all
    private CharSequence defaultEntryName;

    // Whether tapping this goes straight to entering a value, without the list
    private boolean customOnly;

    // The entries this device offers, by value, in their order. With these set, the
    // list can be edited from its dialog, and an edited list is saved beside the setting.
    private Map<String, CharSequence> deviceEntries;

    // Where an edited list is saved, if not beside this setting
    private String listKey;

    // Takes a custom value once it has been entered
    private interface CustomValueListener {
        void onCustomValue(String value);
    }

    public CustomValueListPreference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public CustomValueListPreference(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public CustomValueListPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public CustomValueListPreference(Context context) {
        super(context);
    }

    // The standard entries' names and values
    protected abstract int getEntriesId();
    protected abstract int getEntryValuesId();

    // The name of the entry for a custom value
    protected abstract String getCustomEntryName(String value);

    // Builds the dialog's view for entering a custom value, starting from the current value
    protected abstract View createCustomInput(String currentValue);

    // Reads the value from the view, or shows an error on it and returns null
    protected abstract String readCustomInput(View input);

    protected abstract CharSequence getCustomMessage();

    // The name of an entry in an edited list that isn't a standard or device entry
    protected CharSequence getPlainEntryName(String value) {
        return value;
    }

    // The name shown for a standard entry, from its name in the standard list
    protected CharSequence getStandardEntryName(String value, CharSequence name) {
        return name;
    }

    // The order of the entries, or null to keep them in the order they were given
    protected Comparator<String> getValueOrder() {
        return null;
    }

    @Override
    public void setValue(String value) {
        super.setValue(value);
        addEntryForCustomValue();
    }

    // Adds a first entry with an empty value, for a setting that can be left unset
    // to use a default from elsewhere, like an app's setting using the global one
    public void setDefaultEntry(CharSequence name) {
        defaultEntryName = name;
        resetEntries();
        addEntryForCustomValue();
    }

    // Skips the list, so tapping this goes straight to entering a value. With a default
    // entry, the dialog's Clear button goes back to it.
    public void setCustomOnly(boolean customOnly) {
        this.customOnly = customOnly;
    }

    @Override
    protected void onClick() {
        if (customOnly) {
            showCustomDialog();
        }
        else {
            super.onClick();
        }
    }

    // Offers this device's entries in place of the standard ones, and lets the list be
    // edited. The values are kept in the given order unless there is a value order.
    public void setDeviceEntries(Map<String, CharSequence> entries) {
        List<String> values = new ArrayList<>(entries.keySet());
        sortValues(values);
        deviceEntries = new LinkedHashMap<>();
        for (String value : values) {
            deviceEntries.put(value, entries.get(value));
        }

        resetEntries();
        addEntryForCustomValue();
    }

    // Goes back to the list's entries: the edited list if there is one, else the device's
    // entries, else the standard ones. Call addEntryForCustomValue() after this.
    public void resetEntries() {
        customEntryValue = null;

        CharSequence[] entries;
        CharSequence[] values;
        List<String> listValues = getListValues();
        if (listValues != null) {
            entries = new CharSequence[listValues.size()];
            values = new CharSequence[listValues.size()];
            for (int i = 0; i < listValues.size(); i++) {
                values[i] = listValues.get(i);
                entries[i] = getEntryName(listValues.get(i));
            }
        }
        else {
            entries = getContext().getResources().getTextArray(getEntriesId());
            values = getContext().getResources().getTextArray(getEntryValuesId());
            for (int i = 0; i < entries.length && i < values.length; i++) {
                entries[i] = getStandardEntryName(values[i].toString(), entries[i]);
            }
        }

        if (defaultEntryName != null) {
            entries = prepend(defaultEntryName, entries);
            values = prepend("", values);
        }

        // Values first, so the summary never looks up an entry past the end
        setEntryValues(values);
        setEntries(entries);
    }

    private boolean isListEditable() {
        return deviceEntries != null && !customOnly && getKey() != null && getSharedPreferences() != null;
    }

    private String getListKey() {
        return listKey != null ? listKey : getKey() + "_options";
    }

    // Shares another setting's edited list, like an override sharing the setting it overrides
    public void setListKey(String settingKey) {
        listKey = settingKey + "_options";
    }

    // Opens this setting's dialog, for a setting that's offered somewhere other than a settings list
    public void showSelector() {
        onClick();
    }

    // Picks the entry after the current one, after the last going back to the first
    public void selectNextValue() {
        CharSequence[] values = getEntryValues();
        if (values == null || values.length == 0) {
            return;
        }

        int next = (findIndexOfValue(getValue()) + 1) % values.length;
        String value = values[next].toString();
        if (callChangeListener(value)) {
            setValue(value);
        }
    }

    // The edited list, or null if it hasn't been edited
    private List<String> getEditedValues() {
        if (!isListEditable()) {
            return null;
        }

        String saved = getSharedPreferences().getString(getListKey(), null);
        if (saved == null) {
            return null;
        }

        List<String> values = new ArrayList<>();
        for (String value : saved.split(",")) {
            value = value.trim();
            if (!value.isEmpty() && !values.contains(value)) {
                values.add(value);
            }
        }
        return values.isEmpty() ? null : values;
    }

    // The values the list offers, or null for the standard entries
    private List<String> getListValues() {
        List<String> edited = getEditedValues();
        if (edited != null) {
            return edited;
        }
        return deviceEntries != null ? new ArrayList<>(deviceEntries.keySet()) : null;
    }

    // Saves an edited list, or drops it when it's just the device's entries,
    // so the list keeps following the device (like a foldable's other screen)
    private void saveListValues(List<String> values) {
        SharedPreferences.Editor editor = getSharedPreferences().edit();
        if (new HashSet<>(values).equals(deviceEntries.keySet())) {
            editor.remove(getListKey());
        }
        else {
            StringBuilder saved = new StringBuilder();
            for (String value : values) {
                if (saved.length() > 0) {
                    saved.append(',');
                }
                saved.append(value);
            }
            editor.putString(getListKey(), saved.toString());
        }
        editor.apply();
    }

    // A value's name: the device's name for it, else its standard name, else a plain one
    private CharSequence getEntryName(String value) {
        if (deviceEntries != null && deviceEntries.containsKey(value)) {
            return deviceEntries.get(value);
        }

        CharSequence[] entries = getContext().getResources().getTextArray(getEntriesId());
        CharSequence[] values = getContext().getResources().getTextArray(getEntryValuesId());
        int index = indexOf(values, value);
        if (index >= 0 && index < entries.length) {
            return getStandardEntryName(value, entries[index]);
        }

        return getPlainEntryName(value);
    }

    private void sortValues(List<String> values) {
        Comparator<String> order = getValueOrder();
        if (order != null) {
            Collections.sort(values, order);
        }
    }

    private static CharSequence[] prepend(CharSequence first, CharSequence[] array) {
        CharSequence[] result = new CharSequence[array.length + 1];
        result[0] = first;
        System.arraycopy(array, 0, result, 1, array.length);
        return result;
    }

    // Adds an entry for the current value if none of the entries has it, replacing
    // the entry for an earlier custom value, or picks the nearest entry for an editable
    // list. Call this after changing the entries.
    public void addEntryForCustomValue() {
        CharSequence[] entries = getEntries();
        CharSequence[] values = getEntryValues();
        String value = getValue();
        if (entries == null || values == null || value == null) {
            return;
        }

        // Drop the entry for an earlier custom value
        int oldIndex = customEntryValue != null ? findIndexOfValue(customEntryValue) : -1;
        if (oldIndex >= 0 && !customEntryValue.equals(value)) {
            entries = remove(entries, oldIndex);
            values = remove(values, oldIndex);
            customEntryValue = null;
        }

        if (indexOf(values, value) < 0) {
            // An editable list has no way to remove an entry for a value that isn't in it,
            // so a value that isn't in the list moves to the nearest one instead
            if (isListEditable() && values.length > 0) {
                setEntryValues(values);
                setEntries(entries);
                setValue(findNearestValue(values, value));
                return;
            }

            entries = Arrays.copyOf(entries, entries.length + 1);
            values = Arrays.copyOf(values, values.length + 1);
            entries[entries.length - 1] = getCustomEntryName(value);
            values[values.length - 1] = value;
            customEntryValue = value;
        }

        // Values first, so the summary never looks up an entry past the end
        setEntryValues(values);
        setEntries(entries);
    }

    // The size a value is compared by when finding the nearest one, or -1 if it has none
    protected long getValueSize(String value) {
        return -1;
    }

    // The value nearest in size to the given one, the smaller on a tie, or the first
    // value if sizes can't be compared
    private String findNearestValue(CharSequence[] values, String value) {
        long size = getValueSize(value);
        String nearest = values[0].toString();
        if (size < 0) {
            return nearest;
        }

        long nearestDistance = Long.MAX_VALUE;
        long nearestSize = Long.MAX_VALUE;
        for (CharSequence candidate : values) {
            long candidateSize = getValueSize(candidate.toString());
            if (candidateSize < 0) {
                continue;
            }
            long distance = Math.abs(candidateSize - size);
            if (distance < nearestDistance || (distance == nearestDistance && candidateSize < nearestSize)) {
                nearest = candidate.toString();
                nearestDistance = distance;
                nearestSize = candidateSize;
            }
        }
        return nearest;
    }

    private static CharSequence[] remove(CharSequence[] array, int index) {
        CharSequence[] result = new CharSequence[array.length - 1];
        System.arraycopy(array, 0, result, 0, index);
        System.arraycopy(array, index + 1, result, index, array.length - index - 1);
        return result;
    }

    private static int indexOf(CharSequence[] values, String value) {
        for (int i = 0; i < values.length; i++) {
            if (value.equals(values[i].toString())) {
                return i;
            }
        }
        return -1;
    }

    @Override
    protected void onPrepareDialogBuilder(AlertDialog.Builder builder) {
        super.onPrepareDialogBuilder(builder);

        // An editable list takes custom values by adding them to the list
        if (isListEditable()) {
            // The neutral button, so it sits on the left
            builder.setNeutralButton(R.string.custom_value_edit_list, new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    showEditListDialog();
                }
            });
        }
        else {
            builder.setNeutralButton(R.string.seekbar_custom, new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    showCustomDialog();
                }
            });
        }
    }

    // Shows the list's entries, each unchecked to remove it, with the Add button adding a
    // custom value or any of the device's entries that aren't in it. Nothing changes until Save.
    private void showEditListDialog() {
        final List<String> items = getListValues();
        final Set<String> checked = new HashSet<>(items);

        final ListView listView = new ListView(getContext());
        listView.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);

        final AlertDialog dialog = new AlertDialog.Builder(getContext())
                .setTitle(getTitle())
                .setView(listView)
                .setPositiveButton(R.string.custom_value_list_save, null)
                .setNeutralButton(R.string.custom_value_list_add_button, null)
                .setNegativeButton(android.R.string.cancel, null)
                .create();

        final ArrayAdapter<CharSequence> adapter = new ArrayAdapter<>(dialog.getContext(),
                android.R.layout.simple_list_item_multiple_choice);
        listView.setAdapter(adapter);

        final Runnable refresh = new Runnable() {
            @Override
            public void run() {
                sortValues(items);
                adapter.clear();
                for (String value : items) {
                    adapter.add(getEntryName(value));
                }
                listView.clearChoices();
                for (int i = 0; i < items.size(); i++) {
                    listView.setItemChecked(i, checked.contains(items.get(i)));
                }
            }
        };
        refresh.run();

        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                // The list view has already toggled it
                if (listView.isItemChecked(position)) {
                    checked.add(items.get(position));
                }
                else {
                    checked.remove(items.get(position));
                }
            }
        });

        // Adds values to the list, checked
        final CustomValueListener adder = new CustomValueListener() {
            @Override
            public void onCustomValue(String value) {
                if (!items.contains(value)) {
                    items.add(value);
                }
                checked.add(value);
                refresh.run();
            }
        };

        dialog.show();

        // Replace the buttons' listeners so they don't close the dialog when they shouldn't
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                showAddDialog(items, adder);
            }
        });
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                List<String> values = new ArrayList<>();
                for (String value : items) {
                    if (checked.contains(value)) {
                        values.add(value);
                    }
                }
                if (values.isEmpty()) {
                    Toast.makeText(getContext(), R.string.custom_value_list_empty, Toast.LENGTH_SHORT).show();
                    return;
                }

                saveListValues(values);
                resetEntries();
                addEntryForCustomValue();
                dialog.dismiss();
            }
        });
    }

    // Asks whether to add a custom value, some of the device's entries, or some common
    // ones, leaving out any choice whose entries are all in the list already
    private void showAddDialog(final List<String> items, final CustomValueListener adder) {
        final List<CharSequence> choices = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();

        choices.add(getContext().getString(R.string.custom_value_list_custom_choice));
        actions.add(new Runnable() {
            @Override
            public void run() {
                showCustomDialog(adder, false);
            }
        });

        final Map<String, CharSequence> missingNative = getMissingEntries(deviceEntries, items);
        if (!missingNative.isEmpty()) {
            choices.add(getContext().getString(R.string.custom_value_list_native_choice));
            actions.add(new Runnable() {
                @Override
                public void run() {
                    showPickEntriesDialog(R.string.custom_value_list_native, missingNative, adder);
                }
            });
        }

        Map<String, CharSequence> common = getCommonEntries();
        final Map<String, CharSequence> missingCommon =
                getMissingEntries(common != null ? common : new LinkedHashMap<String, CharSequence>(), items);
        if (!missingCommon.isEmpty()) {
            choices.add(getContext().getString(R.string.custom_value_list_common_choice));
            actions.add(new Runnable() {
                @Override
                public void run() {
                    showPickEntriesDialog(R.string.custom_value_list_common, missingCommon, adder);
                }
            });
        }

        // With only Custom left, there's nothing to choose between
        if (actions.size() == 1) {
            actions.get(0).run();
            return;
        }

        new AlertDialog.Builder(getContext())
                .setTitle(R.string.custom_value_list_add)
                .setItems(choices.toArray(new CharSequence[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        actions.get(which).run();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // Common values that can be added to the list, with their names, or null for none
    protected Map<String, CharSequence> getCommonEntries() {
        return null;
    }

    private static Map<String, CharSequence> getMissingEntries(Map<String, CharSequence> entries, List<String> items) {
        Map<String, CharSequence> missing = new LinkedHashMap<>();
        for (Map.Entry<String, CharSequence> entry : entries.entrySet()) {
            if (!items.contains(entry.getKey())) {
                missing.put(entry.getKey(), entry.getValue());
            }
        }
        return missing;
    }

    // Picks any of the given entries to add to the list
    private void showPickEntriesDialog(int titleId, Map<String, CharSequence> entries, final CustomValueListener adder) {
        final List<String> values = new ArrayList<>(entries.keySet());
        CharSequence[] names = entries.values().toArray(new CharSequence[0]);
        final boolean[] picked = new boolean[values.size()];

        new AlertDialog.Builder(getContext())
                .setTitle(titleId)
                .setMultiChoiceItems(names, picked, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which, boolean isChecked) {
                        picked[which] = isChecked;
                    }
                })
                .setPositiveButton(R.string.custom_value_list_add, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        for (int i = 0; i < values.size(); i++) {
                            if (picked[i]) {
                                adder.onCustomValue(values.get(i));
                            }
                        }
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // Enters a custom value for this setting
    private void showCustomDialog() {
        showCustomDialog(new CustomValueListener() {
            @Override
            public void onCustomValue(String value) {
                if (callChangeListener(value)) {
                    setValue(value);
                }
            }
        }, true);
    }

    // Enters a value, starting from the current one when it's for this setting itself
    private void showCustomDialog(final CustomValueListener listener, boolean forSetting) {
        final View input = createCustomInput(forSetting ? getValue() : null);

        AlertDialog.Builder builder = new AlertDialog.Builder(getContext())
                .setMessage(getCustomMessage())
                .setView(input)
                .setPositiveButton(android.R.string.ok, null)
                .setNegativeButton(android.R.string.cancel, null);

        if (customOnly) {
            // Without the list, its help goes here
            if (PreferenceHelp.hasText(getHelp())) {
                builder.setCustomTitle(PreferenceHelp.createDialogTitle(getContext(), getDialogTitle(), getHelp()));
            }
            else {
                builder.setTitle(getDialogTitle());
            }

            // Without the list, this is the way back to the default
            if (defaultEntryName != null) {
                builder.setNeutralButton(R.string.custom_value_clear, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (callChangeListener("")) {
                            setValue("");
                        }
                    }
                });
            }
        }
        else {
            builder.setTitle(getTitle());
        }

        final AlertDialog dialog = builder.create();
        InputDialogs.showWithKeyboard(dialog, input);

        // Replace the OK button's listener so an invalid value doesn't close the dialog
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                String value = readCustomInput(input);
                if (value == null) {
                    return;
                }

                listener.onCustomValue(value);
                dialog.dismiss();
            }
        });
    }
}
