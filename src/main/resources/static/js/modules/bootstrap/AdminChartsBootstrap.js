const chartObservers = new Map();
const selectedMetrics = new Set(['hours']);

function csvCell(value) {
    let text = String(value ?? '');
    if (typeof value === 'string' && /^[\s]*[=+\-@]/.test(text)) {
        text = `'${text}`;
    }
    return `"${text.replaceAll('"', '""')}"`;
}

function exportChartCsv(element, chart) {
    const option = chart.getOption();
    const series = option.series.filter(item => option.legend?.[0]?.selected?.[item.name] !== false);
    const categoryAxis = [...(option.xAxis || []), ...(option.yAxis || [])].find(axis => axis.type === 'category');
    const isPie = series[0]?.type === 'pie';
    if (!series.length || (!isPie && !categoryAxis?.data?.length)) return;
    const section = document.getElementById('es-admin-workflow-duration-section');
    const isWorkflow = element.id === 'es-admin-workflow-duration-chart';
    const rows = [];
    if (isPie) {
        rows.push([element.dataset.categoryLabel, element.dataset.countLabel]);
        for (const point of series[0].data) {
            if (option.legend?.[0]?.selected?.[point.name] !== false) rows.push([point.name, point.value]);
        }
    } else {
        const headers = [element.dataset.categoryLabel];
        if (isWorkflow) {
            headers.push(element.dataset.tagsLabel, element.dataset.startLabel, element.dataset.endLabel, element.dataset.typeLabel);
        }
        headers.push(...series.map(item => item.name));
        rows.push(headers);
        categoryAxis.data.forEach((category, index) => {
            const row = [category];
            if (isWorkflow) {
                row.push(series[0].data[index]?.tags, section.dataset.startDate, section.dataset.endDate, section.dataset.workflowType);
            }
            for (const item of series) {
                const point = item.data[index];
                if (point !== null && typeof point === 'object') {
                    row.push(point.value);
                } else {
                    row.push(point);
                }
            }
            rows.push(row);
        });
    }
    const blob = new Blob(['\uFEFF', rows.map(row => row.map(csvCell).join(';')).join('\r\n')], {type: 'text/csv;charset=utf-8;'});
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = element.dataset.exportFilename;
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
}

function configureWorkflowMetrics(element, chart, option) {
    const controls = document.getElementById('es-admin-workflow-duration-metrics');
    if (!controls) return false;
    const inputs = controls.querySelectorAll('input[type="checkbox"]');
    for (const input of inputs) {
        input.checked = selectedMetrics.has(input.value);
    }
    const update = () => {
        const series = option.series.filter(item => selectedMetrics.has(item.id));
        const axes = option.xAxis.map((axis, index) => ({
            ...axis, show: series.some(item => item.xAxisIndex === index), nameLocation: 'middle', nameGap: 28
        }));
        element.hidden = series.length === 0;
        document.getElementById('es-admin-workflow-duration-no-metrics').hidden = series.length > 0;
        document.getElementById('es-admin-workflow-duration-export').disabled = series.length === 0;
        element.style.height = `${Math.max(400, option.yAxis.data.length * Math.max(40, series.length * 22) + 200)}px`;
        chart.setOption({...option, xAxis: axes, series,
            legend: {type: 'scroll', top: 0, selectedMode: false}}, {notMerge: true});
        chart.resize();
    };
    for (const input of inputs) {
        input.addEventListener('change', () => {
            if (input.checked) {
                selectedMetrics.add(input.value);
            } else {
                selectedMetrics.delete(input.value);
            }
            update();
        });
    }
    update();
    return true;
}

function initAdminCharts() {
    for (const [element, observer] of chartObservers) {
        if (!element.isConnected) {
            observer.disconnect();
            echarts.getInstanceByDom(element)?.dispose();
            chartObservers.delete(element);
        }
    }
    for (const chartId of ['es-id-signs-count', 'es-id-workflow-status-chart', 'es-admin-workflow-duration-chart', 'es-admin-status-chart', 'es-admin-archive-chart', 'es-admin-signatureLevel-chart']) {
        const element = document.getElementById(chartId);
        if (!element?.dataset.chartConfig || echarts.getInstanceByDom(element)) continue;
        const option = JSON.parse(element.dataset.chartConfig);
        if (option.series[0].type === 'pie') {
            option.series[0].padAngle = 3;
        }
        if (chartId === 'es-admin-workflow-duration-chart') {
            element.style.height = `${Math.max(400, option.series[0].data.length * 40 + 100)}px`;
            option.tooltip.formatter = (params) => {
                const tooltip = document.createElement('div');
                const title = document.createElement('strong');
                title.textContent = params.name;
                tooltip.append(title);
                const values = [[params.seriesName, params.value], [element.dataset.tagsLabel, params.data.tags]];
                for (const [label, value] of values) {
                    if (label == null || value == null) continue;
                    const line = document.createElement('div');
                    line.textContent = `${label} : ${value}`;
                    tooltip.append(line);
                }
                return tooltip;
            };
        }
        const chart = echarts.init(element);
        if (chartId !== 'es-admin-workflow-duration-chart' || !configureWorkflowMetrics(element, chart, option)) {
            chart.setOption(option);
        }
        const observer = new ResizeObserver(() => chart.resize());
        observer.observe(element);
        chartObservers.set(element, observer);
        let exportId = 'es-admin-signs-export';
        if (chartId === 'es-admin-workflow-duration-chart') {
            exportId = 'es-admin-workflow-duration-export';
        }
        if (element.dataset.exportButton) {
            exportId = element.dataset.exportButton;
        }
        if (chartId !== 'es-id-workflow-status-chart') {
            const button = document.getElementById(exportId);
            if (button) button.onclick = () => exportChartCsv(element, chart);
        }
    }
}

initAdminCharts();
document.addEventListener('htmx:after:swap', initAdminCharts);
