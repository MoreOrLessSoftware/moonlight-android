package com.limelight.grid;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.limelight.R;

import java.util.ArrayList;

public abstract class GenericGridAdapter<T> extends BaseAdapter {
    protected final Context context;
    private int layoutId;
    final ArrayList<T> itemList = new ArrayList<>();
    private final LayoutInflater inflater;
    // The size of each item, or 0 to use the layout's own size
    private int itemWidth, itemHeight;

    GenericGridAdapter(Context context, int layoutId) {
        this.context = context;
        this.layoutId = layoutId;

        this.inflater = (LayoutInflater) context.getSystemService(Context.LAYOUT_INFLATER_SERVICE);
    }

    void setLayoutId(int layoutId) {
        if (layoutId != this.layoutId) {
            this.layoutId = layoutId;

            // A size worked out for the old layout doesn't fit the new one
            itemWidth = 0;
            itemHeight = 0;

            // Force the view to be redrawn with the new layout
            notifyDataSetInvalidated();
        }
    }

    // Sizes each item, like to fit a number of columns across the grid
    public void setItemSize(int width, int height) {
        if (width != itemWidth || height != itemHeight) {
            itemWidth = width;
            itemHeight = height;
            notifyDataSetChanged();
        }
    }

    public void clear() {
        itemList.clear();
    }

    @Override
    public int getCount() {
        return itemList.size();
    }

    @Override
    public Object getItem(int i) {
        return itemList.get(i);
    }

    @Override
    public long getItemId(int i) {
        return i;
    }

    public abstract void populateView(View parentView, ImageView imgView, ProgressBar prgView, TextView txtView, ImageView overlayView, ImageView settingsIndicator, T obj);

    @Override
    public View getView(int i, View convertView, ViewGroup viewGroup) {
        if (convertView == null) {
            convertView = inflater.inflate(layoutId, viewGroup, false);
        }

        if (itemWidth > 0 && itemHeight > 0) {
            ViewGroup.LayoutParams params = convertView.getLayoutParams();
            if (params.width != itemWidth || params.height != itemHeight) {
                params.width = itemWidth;
                params.height = itemHeight;
                convertView.setLayoutParams(params);
            }
        }

        ImageView imgView = convertView.findViewById(R.id.grid_image);
        ImageView overlayView = convertView.findViewById(R.id.grid_overlay);
        TextView txtView = convertView.findViewById(R.id.grid_text);
        ProgressBar prgView = convertView.findViewById(R.id.grid_spinner);
        ImageView settingsIndicator = convertView.findViewById(R.id.settings_indicator);

        populateView(convertView, imgView, prgView, txtView, overlayView, settingsIndicator, itemList.get(i));

        return convertView;
    }
}
