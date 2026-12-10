package com.kushan.browser

import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DownloadsActivity : AppCompatActivity() {
    private lateinit var list: LinearLayout
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(15, 17, 19))
        }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(18, 12, 12, 12)
        }
        header.addView(TextView(this).apply {
            text = "下载管理"
            textSize = 18f
            setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(Button(this).apply {
            text = "清空记录"
            setOnClickListener {
                AlertDialog.Builder(this@DownloadsActivity)
                    .setMessage("清空所有下载记录？不会删除已下载的文件。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("清空") { _, _ ->
                        DownloadsStore.clear(this@DownloadsActivity)
                        render()
                    }.show()
            }
        })
        root.addView(header)
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(12, 4, 12, 24)
        }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        render()
    }

    override fun onResume() {
        super.onResume()
        if (::list.isInitialized) render()
    }

    private fun render() {
        list.removeAllViews()
        val records = DownloadsStore.list(this)
        if (records.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "暂无下载记录"
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(Color.LTGRAY)
                setPadding(20, 64, 20, 64)
            })
            return
        }
        records.forEach { record ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(14, 12, 14, 12)
                setBackgroundColor(Color.rgb(27, 31, 34))
            }
            card.addView(TextView(this).apply {
                text = record.name
                textSize = 15f
                setTextColor(Color.WHITE)
            })
            card.addView(TextView(this).apply {
                text = (if (record.success) "已完成" else "失败") + " · " +
                    dateFormat.format(Date(record.time))
                textSize = 12f
                setTextColor(if (record.success) Color.rgb(111, 211, 182) else Color.rgb(235, 120, 120))
                setPadding(0, 5, 0, 3)
            })
            card.addView(TextView(this).apply {
                text = record.url
                textSize = 11f
                setTextColor(Color.LTGRAY)
            })
            card.addView(TextView(this).apply {
                text = record.location
                textSize = 11f
                setTextColor(Color.GRAY)
                setPadding(0, 3, 0, 4)
            })
            card.addView(Button(this).apply {
                text = "删除这条记录"
                setOnClickListener {
                    DownloadsStore.remove(this@DownloadsActivity, record.id)
                    render()
                }
            })
            val lp = LinearLayout.LayoutParams(-1, -2)
            lp.bottomMargin = 10
            list.addView(card, lp)
        }
    }
}
