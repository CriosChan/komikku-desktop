package xyz.nulldev.androidcompat.service;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.app.job.JobWorkItem;

import java.util.Collections;
import java.util.List;

/** No system job scheduler on desktop: jobs run in-process (WorkManager's greedy scheduler). */
public class DesktopJobScheduler extends JobScheduler {
    public static final DesktopJobScheduler INSTANCE = new DesktopJobScheduler();

    @Override public int schedule(JobInfo job) { return RESULT_FAILURE; }
    @Override public int enqueue(JobInfo job, JobWorkItem work) { return RESULT_FAILURE; }
    public int scheduleAsPackage(JobInfo job, String packageName, int userId, String tag) { return RESULT_FAILURE; }
    @Override public void cancel(int jobId) {}
    @Override public void cancelAll() {}
    @Override public List<JobInfo> getAllPendingJobs() { return Collections.emptyList(); }
    @Override public JobInfo getPendingJob(int jobId) { return null; }
}
