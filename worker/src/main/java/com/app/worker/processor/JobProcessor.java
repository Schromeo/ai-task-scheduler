package com.app.worker.processor;

import com.app.common.model.Job;
import com.app.common.model.JobStatus;
import com.app.worker.repository.JobRepository;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.web.client.RestTemplateBuilder; // ⬅️ 新增
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate; // ⬅️ 新增

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap; // ⬅️ 新增
import java.util.Map;     // ⬅️ 新增
import java.util.Optional;

@Service
@EnableScheduling
public class JobProcessor {

    @Autowired
    private JobRepository jobRepository;

    private final RestTemplate restTemplate; // 用来发 HTTP 请求的工具

    // 构造函数注入 RestTemplateBuilder
    public JobProcessor(RestTemplateBuilder builder) {
        this.restTemplate = builder.build();
    }
    
    private static final int LEASE_DURATION_MINUTES = 5;
    // AI 服务的地址 (在 Docker 网络中，主机名就是服务名 ai-analyzer)
    private static final String AI_SERVICE_URL = "http://ai-analyzer:5000/analyze";

    @Scheduled(fixedRate = 5000)
    public void processPendingJobs() {
        // (注意：这里去掉了 @Transactional，因为 HTTP 请求不能放在数据库事务里！
        //  否则网络卡住会把数据库连接也卡死。我们在下面局部使用事务。)
        
        // 1. 拿任务
        Job job = claimNextJob(); 
        if (job == null) {
            System.out.println("...[Worker] M2.5: 没发现新任务，休息 5 秒钟...");
            return;
        }

        long startTime = System.currentTimeMillis(); // ⏱️ 开始计时

        try {
            // 3. 执行任务
            System.out.println(" ");
            System.out.println("🔥🔥🔥 [Worker] M3: “开始处理” Job ID: " + job.getId());

            // 模拟干活 (2秒)
            Thread.sleep(2000); 

            // ⏱️ 结束计时
            long duration = System.currentTimeMillis() - startTime;

            // 4. 完成任务
            completeJob(job);
            System.out.println("✅✅✅ [Worker] M3: “完成” Job ID: " + job.getId() + " (耗时: " + duration + "ms)");

            // 5. 【M3 新增】 呼叫 AI！
            callAiAnalysis(job, duration);

        } catch (Exception e) {
            failJob(job, e.getMessage());
        }
    }

    // --- 辅助方法 (为了把事务粒度变小) ---

    @Transactional // 只有这个小动作需要事务
    public Job claimNextJob() {
        Optional<Job> jobOpt = jobRepository.findNextAvailableJob(Instant.now());
        if (jobOpt.isPresent()) {
            Job job = jobOpt.get();
            job.setStatus(JobStatus.RUNNING);
            job.setCurrentAttempt(job.getCurrentAttempt() + 1);
            job.setLeaseExpiresAt(Instant.now().plus(LEASE_DURATION_MINUTES, ChronoUnit.MINUTES));
            return jobRepository.save(job);
        }
        return null;
    }

    @Transactional
    public void completeJob(Job job) {
        job.setStatus(JobStatus.COMPLETED);
        jobRepository.save(job);
    }

    @Transactional
    public void failJob(Job job, String error) {
        System.err.println("🚨 [Worker] 处理失败: " + error);
        job.setStatus(JobStatus.FAILED);
        jobRepository.save(job);
    }

    // --- 【M3 核心】 调用 AI 服务 ---
    private void callAiAnalysis(Job job, long duration) {
        try {
            // 准备 JSON 数据
            Map<String, Object> metric = new HashMap<>();
            metric.put("jobId", "job-" + job.getId());
            metric.put("durationMs", duration);
            metric.put("status", "SUCCESS");

            // 发送 POST 请求给 Python
            // result 是 AI 返回的 JSON (包含 isAnomaly, score)
            Map result = restTemplate.postForObject(AI_SERVICE_URL, metric, Map.class);

            System.out.println("🤖 [AI 分析结果] Job " + job.getId() + ": " + result);
            
            if (Boolean.TRUE.equals(result.get("isAnomaly"))) {
                System.err.println("⚠️⚠️⚠️ [AI 警告] 发现异常任务！(可能需要人工介入) ⚠️⚠️⚠️");
            }

        } catch (Exception e) {
            // AI 挂了不能影响主流程，只打印个日志
            System.err.println("⚠️ [Worker] 无法连接 AI 服务: " + e.getMessage());
        }
    }
}