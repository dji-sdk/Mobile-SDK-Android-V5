package com.dji.open.pilot.plugin.sampleitem.keymanager.keyvalue;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Filter;
import android.widget.Filterable;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

import androidx.annotation.NonNull;
import androidx.collection.SparseArrayCompat;
import androidx.recyclerview.widget.RecyclerView;
import com.dji.open.pilot.plugin.R;


public class KeyItemAdapter extends RecyclerView.Adapter<KeyItemAdapter.ComViewHolder> implements Filterable {

    private KeyItemActionListener<KeyItem<?, ?>> callback;

    protected List<KeyItem<?, ?>> mFilterList;
    protected Context context;

    /**
     * 供后台过滤线程读取的数据源。
     * 只由主线程通过 {@link #submitFilterSource} 整体替换引用，替换后内容不再变动，
     * 因此后台线程可以无锁安全遍历。
     */
    private volatile List<KeyItem<?, ?>> filterSource;

    /**
     * Filter 在构造期创建并全程复用，不可每次新建：
     * 一是框架依靠实例内部的 mThreadHandler 执行 removeMessages(FILTER_TOKEN) 去重，
     * 每次新建会让去重失效；二是 Filter 构造时把结果回调绑定到当时所在线程的 Looper，
     * 必须固定在创建 Adapter 的主线程上。
     */
    private final Filter keyFilter;


    public KeyItemAdapter(Context context, List<KeyItem<?, ?>> dataList, KeyItemActionListener<KeyItem<?, ?>> callback) {
        this.context = context;
        this.callback = callback;
        this.filterSource = snapshotOf(dataList);
        this.mFilterList = this.filterSource;
        this.keyFilter = createKeyFilter();
    }

    /**
     * 主线程调用：提交一份数据源快照，必须在发起过滤之前调用。
     * 过滤只读快照，因此不会与主线程对原列表的增删并发。
     */
    public void submitFilterSource(@NonNull List<KeyItem<?, ?>> source) {
        filterSource = snapshotOf(source);
    }

    private static List<KeyItem<?, ?>> snapshotOf(@NonNull List<KeyItem<?, ?>> source) {
        return Collections.unmodifiableList(new ArrayList<>(source));
    }

    @Override
    public ComViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        return new ComViewHolder(LayoutInflater.from(context).inflate(R.layout.item_camera_key_list, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ComViewHolder holder, int position) {
        if (mFilterList.size() <= position) {
            return;
        }
        convert(holder, mFilterList.get(position));
    }

    @Override
    public int getItemCount() {
        return mFilterList.size();
    }


    public void convert(ComViewHolder viewHolder, final KeyItem<?, ?> keyItem) {
        if (viewHolder == null || keyItem == null) {
            return;
        }
        TextView textView = viewHolder.getView(R.id.tv_item_name);
        textView.setText(keyItem.getName());
        View container = viewHolder.getView(R.id.params_item);
        container.setBackgroundResource(keyItem.isItemSelected() ? R.drawable.bg_menu_item_selected : 0);
        textView.setOnClickListener(v -> {
            if (callback != null) {
                callback.actionChange(keyItem);
            }
        });
    }


    @Override
    public Filter getFilter() {
        return keyFilter;
    }

    private Filter createKeyFilter() {
        return new Filter() {
            @Override
            protected FilterResults performFiltering(CharSequence constraint) {
                // 只读主线程发布的快照，结果放入局部变量，不在后台线程写 mFilterList
                List<KeyItem<?, ?>> source = filterSource;
                String query = constraint == null ? "" : constraint.toString();

                List<KeyItem<?, ?>> result;
                if (query.isEmpty()) {
                    result = source;
                } else {
                    result = new ArrayList<>();
                    Pattern pattern = buildFuzzyPattern(query);
                    for (KeyItem<?, ?> item : source) {
                        if (pattern.matcher(item.keyInfo.getIdentifier()).find()) {
                            result.add(item);
                        }
                    }
                }

                FilterResults filterResults = new FilterResults();
                filterResults.values = result;
                // count 必须显式赋值：框架把 FilterResults.count 原样传给
                // FilterListener.onFilterComplete()，不赋值则调用方恒收到 0
                filterResults.count = result.size();
                return filterResults;
            }

            @Override
            protected void publishResults(CharSequence constraint, FilterResults filterResults) {
                // mFilterList 只在主线程的 publishResults 中赋值，消除竞争。
                // performFiltering 抛异常时框架会传入空的 FilterResults，这里兜底避免置空。
                @SuppressWarnings("unchecked")
                List<KeyItem<?, ?>> values = (List<KeyItem<?, ?>>) filterResults.values;
                if (values == null) {
                    values = Collections.emptyList();
                }
                mFilterList = values;
                notifyDataSetChanged();
            }
        };
    }

    /**
     * 构造「模糊子序列」匹配模式：查询串的字符需按顺序出现，中间允许任意内容。
     * 每个字符都做转义，否则用户输入 ( [ * + ? \ 等正则元字符会抛
     * PatternSyntaxException，被框架吞掉后表现为列表清空且数量归零。
     */
    private static Pattern buildFuzzyPattern(@NonNull String query) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0, length = query.length(); i < length; i++) {
            if (builder.length() > 0) {
                builder.append(".*");
            }
            builder.append(Pattern.quote(String.valueOf(query.charAt(i))));
        }
        return Pattern.compile(builder.toString(), Pattern.CASE_INSENSITIVE);
    }


    /**
     * 缓存容器
     */
    public class ComViewHolder extends RecyclerView.ViewHolder {

        private View convertView;
        private SparseArrayCompat<View> views;

        public ComViewHolder(View itemView) {
            super(itemView);
            this.convertView = itemView;
            this.views = new SparseArrayCompat<>();
        }


        public <T extends View> T getView(int layoutId) {
            View view = views.get(layoutId);
            if (view == null) {
                view = convertView.findViewById(layoutId);
                views.put(layoutId, view);
            }
            return (T) view;
        }
    }

}
