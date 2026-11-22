package com.limelight.ui;

import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import com.limelight.R;

// Lays its children out in a row, starting a new row below when the next one doesn't fit.
// Each child's margins space it from the others, except that a child's end margin isn't
// needed to fit it at the end of a row. Children are centered vertically in their row.
// It lays out left to right only.
public class FlowLayout extends ViewGroup {
    // The space between rows
    private final int lineSpacing;

    public FlowLayout(Context context, AttributeSet attrs) {
        super(context, attrs);

        TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.FlowLayout);
        lineSpacing = a.getDimensionPixelSize(R.styleable.FlowLayout_lineSpacing, 0);
        a.recycle();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int maxWidth = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED ?
                Integer.MAX_VALUE :
                MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight();

        int x = 0;
        int y = 0;
        int lineHeight = 0;
        int widest = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) {
                continue;
            }

            measureChildWithMargins(child, widthMeasureSpec, 0, heightMeasureSpec, 0);
            MarginLayoutParams lp = (MarginLayoutParams) child.getLayoutParams();
            int width = lp.getMarginStart() + child.getMeasuredWidth();
            int height = lp.topMargin + child.getMeasuredHeight() + lp.bottomMargin;

            if (x > 0 && x + width > maxWidth) {
                y += lineHeight + lineSpacing;
                x = 0;
                lineHeight = 0;
            }

            widest = Math.max(widest, x + width);
            x += width + lp.getMarginEnd();
            lineHeight = Math.max(lineHeight, height);
        }

        setMeasuredDimension(
                resolveSize(widest + getPaddingLeft() + getPaddingRight(), widthMeasureSpec),
                resolveSize(y + lineHeight + getPaddingTop() + getPaddingBottom(), heightMeasureSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int maxWidth = r - l - getPaddingLeft() - getPaddingRight();
        int count = getChildCount();

        int y = getPaddingTop();
        int lineStart = 0;
        while (lineStart < count) {
            // Find the children on this row and its height
            int x = 0;
            int lineHeight = 0;
            int lineEnd = lineStart;
            for (; lineEnd < count; lineEnd++) {
                View child = getChildAt(lineEnd);
                if (child.getVisibility() == GONE) {
                    continue;
                }

                MarginLayoutParams lp = (MarginLayoutParams) child.getLayoutParams();
                int width = lp.getMarginStart() + child.getMeasuredWidth();
                if (x > 0 && x + width > maxWidth) {
                    break;
                }
                x += width + lp.getMarginEnd();
                lineHeight = Math.max(lineHeight, lp.topMargin + child.getMeasuredHeight() + lp.bottomMargin);
            }

            // Then place them, centered vertically in the row
            x = getPaddingLeft();
            for (int i = lineStart; i < lineEnd; i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) {
                    continue;
                }

                MarginLayoutParams lp = (MarginLayoutParams) child.getLayoutParams();
                int childHeight = lp.topMargin + child.getMeasuredHeight() + lp.bottomMargin;
                int left = x + lp.getMarginStart();
                int top = y + (lineHeight - childHeight) / 2 + lp.topMargin;
                child.layout(left, top, left + child.getMeasuredWidth(), top + child.getMeasuredHeight());
                x = left + child.getMeasuredWidth() + lp.getMarginEnd();
            }

            y += lineHeight + lineSpacing;
            lineStart = lineEnd;
        }
    }

    @Override
    public LayoutParams generateLayoutParams(AttributeSet attrs) {
        return new MarginLayoutParams(getContext(), attrs);
    }

    @Override
    protected LayoutParams generateDefaultLayoutParams() {
        return new MarginLayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }

    @Override
    protected LayoutParams generateLayoutParams(LayoutParams p) {
        return p instanceof MarginLayoutParams ? new MarginLayoutParams((MarginLayoutParams) p) : new MarginLayoutParams(p);
    }

    @Override
    protected boolean checkLayoutParams(LayoutParams p) {
        return p instanceof MarginLayoutParams;
    }
}
