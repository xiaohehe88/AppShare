package com.doubao.appshare;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;

import java.io.File;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class AppListAdapter extends BaseAdapter {

    public interface Listener {
        void onRowClick(AppEntry entry);

        void onShareClick(AppEntry entry);

        void onSelectionChanged();
    }

    private final Context context;
    private final LayoutInflater inflater;
    private final Listener listener;
    private final List<AppEntry> all = new ArrayList<>();
    private final List<AppEntry> shown = new ArrayList<>();
    private final Set<String> selected = new LinkedHashSet<>();
    private String query = "";
    private int scope = 0;
    private boolean multiSelect;

    public AppListAdapter(Context context, Listener listener) {
        this.context = context;
        this.listener = listener;
        this.inflater = LayoutInflater.from(context);
    }

    public void submit(List<AppEntry> data) {
        all.clear();
        all.addAll(data);
        // 清掉已经不存在的选中项
        Set<String> alive = new HashSet<>();
        for (AppEntry e : all) alive.add(e.pkg);
        selected.retainAll(alive);
        applyFilter();
    }

    public void setQuery(String q) {
        this.query = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        applyFilter();
    }

    public void setMultiSelect(boolean on) {
        if (multiSelect == on) return;
        multiSelect = on;
        if (!on) selected.clear();
        notifyDataSetChanged();
    }

    public boolean isMultiSelect() {
        return multiSelect;
    }

    public void toggle(AppEntry e) {
        if (!selected.remove(e.pkg)) selected.add(e.pkg);
        notifyDataSetChanged();
        listener.onSelectionChanged();
    }

    public void clearSelection() {
        selected.clear();
        notifyDataSetChanged();
        listener.onSelectionChanged();
    }

    public int selectedCount() {
        return selected.size();
    }

    public List<AppEntry> selectedEntries() {
        List<AppEntry> out = new ArrayList<>();
        for (AppEntry e : all) if (selected.contains(e.pkg)) out.add(e);
        return out;
    }

    public int totalCount() {
        return all.size();
    }

    /** 0 全部 / 1 安装应用 / 2 系统应用 */
    public void setScope(int scope) {
        this.scope = scope;
        applyFilter();
    }

    private void applyFilter() {
        shown.clear();
        for (AppEntry e : all) {
            if (scope == 1 && e.system) continue;
            if (scope == 2 && !e.system) continue;
            if (!query.isEmpty() && !e.searchKey().contains(query)) continue;
            shown.add(e);
        }
        notifyDataSetChanged();
    }

    private static String metaOf(AppEntry e) {
        StringBuilder sb = new StringBuilder();
        if (!e.versionName.isEmpty()) sb.append('v').append(e.versionName);
        else sb.append("版本 ").append(e.versionCode);
        boolean readable = !e.apkFiles.isEmpty();
        for (File f : e.apkFiles) {
            if (!f.canRead()) {
                readable = false;
                break;
            }
        }
        sb.append(" · ").append(readable ? ApkSharer.humanSize(e.size) : "大小未知");
        if (e.isSplit()) sb.append(" · 拆分 ").append(e.apkFiles.size()).append(" 个包");
        if (e.system) sb.append(" · 系统");
        if (!readable) sb.append(" · 受限");
        if (e.self) sb.append(" · 本应用");
        return sb.toString();
    }

    @Override
    public int getCount() {
        return shown.size();
    }

    @Override
    public AppEntry getItem(int position) {
        return shown.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        View row = convertView;
        if (row == null) {
            row = inflater.inflate(R.layout.row_app, parent, false);
        }
        final AppEntry e = getItem(position);
        boolean isSelected = selected.contains(e.pkg);

        row.setBackground(Ui.card(context, row, multiSelect && isSelected));

        ImageView icon = row.findViewById(R.id.icon);
        if (e.icon != null) icon.setImageDrawable(e.icon);
        else icon.setImageResource(android.R.drawable.sym_def_app_icon);

        TextView name = row.findViewById(R.id.name);
        TextView pkg = row.findViewById(R.id.pkg);
        TextView meta = row.findViewById(R.id.meta);
        name.setText(e.label);
        pkg.setText(e.pkg);
        meta.setText(metaOf(e));

        ImageButton share = row.findViewById(R.id.shareBtn);
        share.setVisibility(multiSelect ? View.GONE : View.VISIBLE);
        share.setOnClickListener(v -> listener.onShareClick(e));

        CheckBox check = row.findViewById(R.id.check);
        check.setVisibility(multiSelect ? View.VISIBLE : View.GONE);
        check.setChecked(isSelected);

        row.setOnClickListener(v -> listener.onRowClick(e));
        row.setOnLongClickListener(v -> {
            if (!multiSelect) {
                setMultiSelect(true);
                toggle(e);
                return true;
            }
            return false;
        });
        return row;
    }
}
